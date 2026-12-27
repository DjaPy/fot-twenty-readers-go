package excel

import (
	"fmt"
	"strconv"

	"github.com/xuri/excelize/v2"
)

const (
	firstDayRow = 3
	lastDayRow  = 33

	calendarColumnWidth = 8.0
	blankRowHeight      = 13.5
	headerRowHeight     = 21.75
	dayRowHeight        = 18.75

	fontTrebuchet = "Trebuchet MS"
	calendarPink  = "FF8080"
	calendarGrey  = "AAAAAA"
	calendarBlack = "000000"
	calendarWhite = "FFFFFF"

	borderThin   = 1 // Excelize border style IDs.
	borderDotted = 4
)

var calendarMonths = [...]struct{ column, text string }{
	{"B", "ЯНВ"}, {"C", "ФЕВ"}, {"D", "МАР"}, {"E", "АПР"},
	{"F", "МАЙ"}, {"G", "ИЮН"}, {"H", "ИЮЛ"}, {"I", "АВГ"},
	{"J", "СЕН"}, {"K", "ОКТ"}, {"L", "НОЯ"}, {"M", "ДЕК"},
}

// Border variants keep grey grid lines from crossing the pink pause.
type slotEdges uint8

const (
	omitLeft slotEdges = 1 << iota
	omitRight
	dottedTop
	dottedBottom
	dottedLeft
)

type calendarStyles struct {
	xls                                     *excelize.File
	empty, topLeft, reader, header, january int
	day, firstDay, pause                    int
	readings                                map[slotEdges]int
}

func newCalendarStyles(xls *excelize.File) (*calendarStyles, error) {
	s := &calendarStyles{xls: xls, readings: make(map[slotEdges]int)}
	monthFont := excelize.Font{Family: "Calibri", Size: 16, Color: calendarPink}
	dayFont := excelize.Font{Family: fontTrebuchet, Size: 12, Color: calendarBlack}
	for _, item := range []struct {
		id    *int
		style excelize.Style
	}{
		{&s.empty, excelize.Style{Border: gridBorders(0)}},
		{&s.topLeft, excelize.Style{Border: gridBorders(dottedBottom)}},
		{&s.reader, cellStyle(
			excelize.Font{Family: fontTrebuchet, Size: 15, Bold: true, Color: calendarBlack},
			"center", calendarWhite, dottedBorder("left", "right", "top", "bottom"),
		)},
		{&s.header, cellStyle(monthFont, "center", calendarWhite, gridBorders(0))},
		{&s.january, cellStyle(monthFont, "center", calendarWhite, gridBorders(dottedLeft))},
		{&s.day, cellStyle(dayFont, "left", calendarWhite, gridBorders(0))},
		{&s.firstDay, cellStyle(dayFont, "left", calendarWhite, gridBorders(dottedTop))},
		{&s.pause, cellStyle(readingFont(), "center", calendarPink, dottedBorder("top", "bottom"))},
	} {
		id, err := xls.NewStyle(&item.style)
		if err != nil {
			return nil, fmt.Errorf("create calendar style: %w", err)
		}
		*item.id = id
	}
	return s, nil
}

func readingFont() excelize.Font {
	return excelize.Font{Family: fontTrebuchet, Size: 14, Color: calendarBlack}
}

func cellStyle(font excelize.Font, horizontal, fill string, borders []excelize.Border) excelize.Style {
	return excelize.Style{
		Font:      &font,
		Alignment: &excelize.Alignment{Horizontal: horizontal, Vertical: "center", WrapText: true},
		Fill:      excelize.Fill{Type: "pattern", Pattern: 1, Color: []string{fill}},
		Border:    borders,
	}
}

func gridBorders(edges slotEdges) []excelize.Border {
	borders := make([]excelize.Border, 0, 4)
	for _, edge := range []struct {
		side string
		omit slotEdges
		dots slotEdges
	}{
		{"left", omitLeft, dottedLeft}, {"right", omitRight, 0}, {"top", 0, dottedTop}, {"bottom", 0, dottedBottom},
	} {
		if edges&edge.omit != 0 {
			continue
		}
		if edges&edge.dots != 0 {
			borders = append(borders, excelize.Border{Type: edge.side, Color: calendarBlack, Style: borderDotted})
		} else {
			borders = append(borders, excelize.Border{Type: edge.side, Color: calendarGrey, Style: borderThin})
		}
	}
	return borders
}

func dottedBorder(sides ...string) []excelize.Border {
	borders := make([]excelize.Border, 0, len(sides))
	for _, side := range sides {
		borders = append(borders, excelize.Border{Type: side, Color: calendarBlack, Style: borderDotted})
	}
	return borders
}

func (s *calendarStyles) reading(edges slotEdges) (int, error) {
	if id, ok := s.readings[edges]; ok {
		return id, nil
	}
	style := cellStyle(readingFont(), "center", calendarWhite, gridBorders(edges))
	id, err := s.xls.NewStyle(&style)
	if err != nil {
		return 0, fmt.Errorf("create reading cell style: %w", err)
	}
	s.readings[edges] = id
	return id, nil
}

func (s *calendarStyles) setLayout(sheet string, reader int) error {
	showGridLines := false
	if err := s.xls.SetSheetView(sheet, 0, &excelize.ViewOptions{ShowGridLines: &showGridLines}); err != nil {
		return fmt.Errorf("hide default gridlines: %w", err)
	}
	if err := s.xls.SetColWidth(sheet, "A", "N", calendarColumnWidth); err != nil {
		return fmt.Errorf("set calendar column widths: %w", err)
	}
	for row := 1; row <= lastDayRow; row++ {
		height := dayRowHeight
		switch row {
		case 1:
			height = blankRowHeight
		case 2:
			height = headerRowHeight
		}
		if err := s.xls.SetRowHeight(sheet, row, height); err != nil {
			return fmt.Errorf("set calendar row %d height: %w", row, err)
		}
	}
	if err := s.xls.SetCellStyle(sheet, "A1", "N33", s.empty); err != nil {
		return fmt.Errorf("style calendar grid: %w", err)
	}
	if err := s.xls.SetCellStyle(sheet, "A1", "A1", s.topLeft); err != nil {
		return fmt.Errorf("style cell A1: %w", err)
	}
	if err := s.setCell(sheet, "A2", strconv.Itoa(reader), s.reader); err != nil {
		return err
	}
	for _, month := range calendarMonths {
		style := s.header
		if month.column == "B" {
			style = s.january
		}
		if err := s.setCell(sheet, month.column+"2", month.text, style); err != nil {
			return err
		}
	}
	for row := firstDayRow; row <= lastDayRow; row++ {
		day := strconv.Itoa(row - firstDayRow + 1)
		leftStyle := s.day
		if row == firstDayRow {
			leftStyle = s.firstDay
		}
		addressRow := strconv.Itoa(row)
		if err := s.setCell(sheet, "A"+addressRow, day, leftStyle); err != nil {
			return err
		}
		if err := s.setCell(sheet, "N"+addressRow, day, s.day); err != nil {
			return err
		}
	}
	return nil
}

func (s *calendarStyles) setCell(sheet, address, value string, style int) error {
	if err := s.xls.SetCellValue(sheet, address, value); err != nil {
		return fmt.Errorf("write cell %s: %w", address, err)
	}
	if err := s.xls.SetCellStyle(sheet, address, address, style); err != nil {
		return fmt.Errorf("style cell %s: %w", address, err)
	}
	return nil
}
