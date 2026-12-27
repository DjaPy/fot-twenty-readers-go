package services_test

import (
	"bytes"
	"fmt"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"testing"
	"time"

	"github.com/DjaPy/fot-twenty-readers-go/internal/kathismas/domain"
	"github.com/DjaPy/fot-twenty-readers-go/internal/kathismas/domain/services"
)

// Regenerate the shared Kotlin/Go fixture from the repository root:
// UPDATE_CALENDAR_PARITY=1 go test ./internal/kathismas/domain/services -run '^TestCalendarParityFixture$' -count=1
func TestCalendarParityFixture(t *testing.T) {
	fixturePath := filepath.Join("..", "..", "..", "..", "android", "app", "src", "test", "resources", "calendar-parity.csv")
	generated := generateCalendarParityFixture(t)
	if os.Getenv("UPDATE_CALENDAR_PARITY") == "1" {
		if err := os.WriteFile(fixturePath, generated, 0o644); err != nil {
			t.Fatal(err)
		}
	}
	fixture, err := os.ReadFile(fixturePath)
	if err != nil {
		t.Fatal(err)
	}
	fixture = bytes.ReplaceAll(fixture, []byte("\r\n"), []byte("\n"))
	if !bytes.Equal(fixture, generated) {
		t.Fatal("calendar parity fixture differs from Go output; regenerate it and review the diff")
	}
}

func generateCalendarParityFixture(t *testing.T) []byte {
	t.Helper()
	cases := []struct{ year, startOffset, reader int }{
		{2024, 5, 1},  // Leap year, ending on kathisma 20.
		{2025, 1, 1},  // Continues 2024, with two more rollover years below.
		{2025, 20, 1}, // Reading wraps on Jan 2.
		{2025, 20, 2}, // Reader's starting offset wraps to 1.
		{2025, 20, 20},
		{2026, 16, 1},
		{2027, 11, 1},  // Abstention crosses a month boundary.
		{2100, 20, 20}, // Non-leap century year, with a different Julian-to-Gregorian shift.
	}

	var fixture bytes.Buffer
	fmt.Fprintln(&fixture, "month,start_offset,reader_number,next_start_offset,kathismas_by_day")
	for _, tc := range cases {
		calendar := services.CreateCalendarForGroup(tc.startOffset, tc.year)
		schedule, ok := calendar[tc.reader]
		if !ok {
			t.Fatalf("no calendar for reader %d (%d, offset %d)", tc.reader, tc.year, tc.startOffset)
		}
		readerOne, ok := calendar[1]
		if !ok {
			t.Fatalf("no calendar for reader one (%d, offset %d)", tc.year, tc.startOffset)
		}
		previous := domain.CalendarOfReader{Calendar: domain.CalendarMap{1: readerOne}}
		nextOffset := previous.CalculateNextStartOffset()

		for month := time.January; month <= time.December; month++ {
			first := time.Date(tc.year, month, 1, 0, 0, 0, 0, time.UTC)
			kathismas := make([]string, 0, 31)
			for date := first; date.Month() == month; date = date.AddDate(0, 0, 1) {
				// Go omits days without reading; its date lookup returns the zero value.
				kathismas = append(kathismas, strconv.Itoa(schedule[date.YearDay()]))
			}
			fmt.Fprintf(&fixture, "%s,%d,%d,%d,%s\n", first.Format("2006-01"), tc.startOffset, tc.reader,
				nextOffset, strings.Join(kathismas, " "))
		}
	}
	return fixture.Bytes()
}
