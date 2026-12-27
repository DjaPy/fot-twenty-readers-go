package excel

import (
	"fmt"
	"strconv"
	"testing"
	"time"

	"github.com/DjaPy/fot-twenty-readers-go/internal/kathismas/domain"
	"github.com/DjaPy/fot-twenty-readers-go/internal/kathismas/domain/services"
	"github.com/stretchr/testify/assert"
	"github.com/stretchr/testify/require"
	"github.com/xuri/excelize/v2"
)

func TestReaderWorkbookLayout(t *testing.T) {
	book := testWorkbook(t, 2027)
	sheets := book.GetSheetList()
	require.Len(t, sheets, 20)
	assert.Equal(t, "Чтец 1", book.GetSheetName(book.GetActiveSheetIndex()))
	for index, sheet := range sheets {
		assert.Equal(t, fmt.Sprintf("Чтец %d", index+1), sheet)
		assertCell(t, book, sheet, "A2", strconv.Itoa(index+1))
		assertCell(t, book, sheet, "A3", "1")
		assertCell(t, book, sheet, "N33", "31")
		assertCell(t, book, sheet, "D2", "МАР")
		view, err := book.GetSheetView(sheet, 0)
		require.NoError(t, err)
		require.NotNil(t, view.ShowGridLines)
		assert.False(t, *view.ShowGridLines)
	}

	const sheet = "Чтец 1"
	for _, col := range []string{"A", "B", "M", "N"} {
		width, err := book.GetColWidth(sheet, col)
		require.NoError(t, err)
		assert.Equal(t, 8.0, width)
	}
	for row, height := range map[int]float64{1: 13.5, 2: 21.75, 3: 18.75, 33: 18.75} {
		got, err := book.GetRowHeight(sheet, row)
		require.NoError(t, err)
		assert.Equal(t, height, got)
	}
	number := getStyle(t, book, sheet, "A2")
	assert.True(t, number.Font.Bold)
	assert.Len(t, number.Border, 4)
	for _, border := range number.Border {
		assert.Equal(t, borderDotted, border.Style)
	}
	assert.Equal(t, calendarPink, getStyle(t, book, sheet, "D2").Font.Color)
	regular := getStyle(t, book, sheet, "B3")
	assert.Equal(t, 14.0, regular.Font.Size)
	assert.Equal(t, "center", regular.Alignment.Horizontal)
	assert.Len(t, regular.Border, 4)
	for _, border := range regular.Border {
		assert.Equal(t, calendarGrey, border.Color)
		assert.Equal(t, borderThin, border.Style)
	}
	assert.Equal(t, "left", getStyle(t, book, sheet, "N3").Alignment.Horizontal)
}

func TestReaderWorkbookSortsSparseReaderNumbers(t *testing.T) {
	book, err := renderCalendar(map[int][]int{1: {1}}, domain.CalendarMap{
		20: {1: 3},
		2:  {1: 6},
		10: {1: 9},
	}, 2027)
	require.NoError(t, err)
	t.Cleanup(func() { require.NoError(t, book.Close()) })
	assert.Equal(t, []string{"Чтец 2", "Чтец 10", "Чтец 20"}, book.GetSheetList())
	assert.Equal(t, "Чтец 2", book.GetSheetName(book.GetActiveSheetIndex()))
	assertCell(t, book, "Чтец 2", "B3", "6")
	assertCell(t, book, "Чтец 10", "B3", "9")
	assertCell(t, book, "Чтец 20", "B3", "3")
}

func TestReaderWorkbookDatesAndPause(t *testing.T) {
	for _, tc := range []struct {
		year, februaryDays int
		pauseStart         string
		pauseEnd           string
	}{
		{2026, 28, "2026-04-09", "2026-04-18"},
		{2027, 28, "2027-04-29", "2027-05-08"},
		{2028, 29, "2028-04-13", "2028-04-22"},
	} {
		t.Run(strconv.Itoa(tc.year), func(t *testing.T) {
			book := testWorkbook(t, tc.year)
			sheet := "Чтец 1"
			assertCell(t, book, sheet, "B3", "15")
			reading := 15
			for d := time.Date(tc.year, time.January, 1, 0, 0, 0, 0, time.UTC); d.Year() == tc.year; d = d.AddDate(0, 0, 1) {
				address, err := excelize.CoordinatesToCellName(int(d.Month())+1, d.Day()+2)
				require.NoError(t, err)
				style := getStyle(t, book, sheet, address)
				stamp := d.Format(time.DateOnly)
				if stamp >= tc.pauseStart && stamp <= tc.pauseEnd {
					assertCell(t, book, sheet, address, "")
					assert.Equal(t, []string{calendarPink}, style.Fill.Color, address)
					assert.ElementsMatch(t, []excelize.Border{
						{Type: "top", Color: calendarBlack, Style: borderDotted},
						{Type: "bottom", Color: calendarBlack, Style: borderDotted},
					}, style.Border, address)
					continue
				}
				assertCell(t, book, sheet, address, strconv.Itoa(reading))
				assert.Equal(t, []string{calendarWhite}, style.Fill.Color, address)
				reading = reading%20 + 1
			}
			for day := tc.februaryDays + 1; day <= 31; day++ {
				address := "C" + strconv.Itoa(day+2)
				assertCell(t, book, sheet, address, "")
				assert.NotContains(t, getStyle(t, book, sheet, address).Fill.Color, calendarPink)
			}
		})
	}
}

func testWorkbook(t *testing.T, year int) *excelize.File {
	t.Helper()
	start := time.Date(year, time.January, 1, 0, 0, 0, 0, time.UTC)
	book, err := renderCalendar(services.GetCalendarYear(start, year), services.CreateCalendarForGroup(15, year), year)
	require.NoError(t, err)
	t.Cleanup(func() { require.NoError(t, book.Close()) })
	buffer, err := book.WriteToBuffer()
	require.NoError(t, err)
	parsed, err := excelize.OpenReader(buffer)
	require.NoError(t, err)
	t.Cleanup(func() { require.NoError(t, parsed.Close()) })
	return parsed
}

func getStyle(t *testing.T, book *excelize.File, sheet, address string) *excelize.Style {
	t.Helper()
	id, err := book.GetCellStyle(sheet, address)
	require.NoError(t, err)
	style, err := book.GetStyle(id)
	require.NoError(t, err)
	return style
}

func assertCell(t *testing.T, book *excelize.File, sheet, address, want string) {
	t.Helper()
	value, err := book.GetCellValue(sheet, address)
	require.NoError(t, err)
	assert.Equal(t, want, value, "%s!%s", sheet, address)
}
