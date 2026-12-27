package excel

import (
	"errors"
	"fmt"
	"maps"
	"slices"
	"strconv"
	"time"

	"github.com/DjaPy/fot-twenty-readers-go/internal/kathismas/domain"
	"github.com/DjaPy/fot-twenty-readers-go/internal/kathismas/domain/services"
	"github.com/xuri/excelize/v2"
)

func CreateXlSCalendar(startDate time.Time, startKathisma, year int) ([]byte, error) {
	if year == 0 {
		year = startDate.Year()
	}
	return exportCalendar(
		services.GetCalendarYear(startDate, year),
		services.CreateCalendar(startDate, startKathisma, year),
		year,
	)
}

type CalendarGeneratorImpl struct{}

func NewCalendarGenerator() *CalendarGeneratorImpl {
	return &CalendarGeneratorImpl{}
}

func (g *CalendarGeneratorImpl) GenerateForGroup(
	year, startOffset int,
) ([]byte, domain.CalendarMap, error) {
	if year == 0 {
		year = time.Now().Year()
	}

	startDate := time.Date(year, time.January, 1, 0, 0, 0, 0, time.UTC)
	calendarTable := services.GetCalendarYear(startDate, year)
	calendarData := services.CreateCalendarForGroup(startOffset, year)
	xlsx, err := exportCalendar(calendarTable, calendarData, year)
	if err != nil {
		return nil, nil, err
	}
	return xlsx, calendarData, nil
}

func exportCalendar(
	calendarTable map[int][]int, schedules domain.CalendarMap, year int,
) (_ []byte, err error) {
	xls, err := renderCalendar(calendarTable, schedules, year)
	if err != nil {
		return nil, err
	}
	defer func() { err = errors.Join(err, xls.Close()) }()

	// Preserve the existing standalone file as well as the download response.
	if saveErr := xls.SaveAs(getPathForFile().outFile); saveErr != nil {
		return nil, fmt.Errorf("save calendar: %w", saveErr)
	}
	buffer, err := xls.WriteToBuffer()
	if err != nil {
		return nil, fmt.Errorf("write calendar buffer: %w", err)
	}
	return buffer.Bytes(), nil
}

func renderCalendar(
	calendarTable map[int][]int, schedules domain.CalendarMap, year int,
) (_ *excelize.File, err error) {
	if len(schedules) == 0 {
		return nil, errors.New("calendar contains no reader schedules")
	}
	xls := excelize.NewFile()
	defer func() {
		if err != nil {
			err = errors.Join(err, xls.Close())
		}
	}()
	styles, err := newCalendarStyles(xls)
	if err != nil {
		return nil, err
	}

	readers := slices.Sorted(maps.Keys(schedules))
	for _, reader := range readers {
		sheet := fmt.Sprintf("Чтец %d", reader)
		if _, sheetErr := xls.NewSheet(sheet); sheetErr != nil {
			return nil, fmt.Errorf("create sheet %q: %w", sheet, sheetErr)
		}
		if renderErr := renderReaderSheet(styles, sheet, reader, calendarTable, schedules[reader], year); renderErr != nil {
			return nil, fmt.Errorf("format sheet %q: %w", sheet, renderErr)
		}
	}
	firstSheet := fmt.Sprintf("Чтец %d", readers[0])
	if deleteErr := xls.DeleteSheet("Sheet1"); deleteErr != nil {
		return nil, fmt.Errorf("remove blank sheet: %w", deleteErr)
	}
	index, err := xls.GetSheetIndex(firstSheet)
	if err != nil {
		return nil, fmt.Errorf("get index of first reader sheet: %w", err)
	}
	xls.SetActiveSheet(index)
	return xls, nil
}

func renderReaderSheet(
	styles *calendarStyles, sheet string, reader int, dateTable map[int][]int, schedule map[int]int, year int,
) error {
	if err := styles.setLayout(sheet, reader); err != nil {
		return err
	}
	// A missing value is a pause only on a real date, not in padding such as February 30.
	paused := func(month, row int) bool {
		days := dateTable[month]
		if row < 0 || row >= len(days) {
			return false
		}
		date := time.Date(year, time.Month(month), days[row], 0, 0, 0, 0, time.UTC)
		_, hasReading := schedule[date.YearDay()]
		return !hasReading
	}

	for col, label := range calendarMonths {
		month := col + 1
		for row, day := range dateTable[month] {
			address := label.column + strconv.Itoa(row+firstDayRow)
			date := time.Date(year, time.Month(month), day, 0, 0, 0, 0, time.UTC)
			reading, hasReading := schedule[date.YearDay()]
			value, style := "", styles.pause
			if hasReading {
				value = strconv.Itoa(reading)
				var edges slotEdges
				if paused(month-1, row) {
					edges |= omitLeft
				}
				if paused(month+1, row) {
					edges |= omitRight
				}
				if paused(month, row-1) {
					edges |= dottedTop
				}
				if paused(month, row+1) {
					edges |= dottedBottom
				}
				var err error
				style, err = styles.reading(edges)
				if err != nil {
					return err
				}
			}
			if err := styles.setCell(sheet, address, value, style); err != nil {
				return err
			}
		}
	}
	return nil
}
