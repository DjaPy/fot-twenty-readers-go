#!/usr/bin/env python3
"""Prepare a private local Android import from the supplied four-page 2026 PDF.

This is a layout-specific, macOS-only preparation tool, not a general PDF importer.
It prints no names, checks that all original text survives in order, and refuses
unknown layout and existing outputs. Review the result against the PDF before use.
"""

import argparse
import json
import os
import re
import subprocess
import sys
import unicodedata
from pathlib import Path


EXTRACT_PAGES = r"""
ObjC.import('Foundation'); ObjC.import('PDFKit');
function run(argv) {
    var doc = $.PDFDocument.alloc.initWithURL($.NSURL.fileURLWithPath(argv[0]));
    if (doc.isNil()) throw Error('Cannot open PDF');
    var pages = [];
    for (var i = 0; i < doc.pageCount; i++) {
        var value = doc.pageAtIndex(i).string;
        pages.push(value.isNil() ? '' : ObjC.unwrap(value));
    }
    return JSON.stringify(pages);
}
"""


def extract(path):
    result = subprocess.run(
        ['/usr/bin/osascript', '-l', 'JavaScript', '-', str(path.resolve(strict=True))],
        input=EXTRACT_PAGES, capture_output=True, text=True, check=True,
    )
    return [[line.strip() for line in page.splitlines() if line.strip()] for page in json.loads(result.stdout)]


def without_stress(text):
    return ''.join(letter for letter in unicodedata.normalize('NFD', text)
                   if letter not in ('\u0300', '\u0301')).casefold()


def convert(pages):
    if list(map(len, pages)) != [36, 20, 34, 21]:
        raise ValueError('unexpected page layout')
    one, two, three, four = pages
    for line, heading in [(one[0], '1. спаси господи'), (one[20], '2. о здравии'),
                          (three[0], '2.1 спаси господи'), (three[9], '3. упокой, господи')]:
        if not without_stress(line).startswith(heading):
            raise ValueError('unexpected Slava heading')

    slots = {str(n): {'displayName': '', 'health': '', 'repose': ''} for n in range(1, 21)}

    def block(id_, text, kind='text'):
        return {'id': id_, 'kind': kind, 'text': text if isinstance(text, str) else '\n'.join(text)}

    def slot_block(id_, list_, field, lines):
        content = '\n'.join(lines)
        markers = list(re.finditer(r'(?<!\S)(20|1[0-9]|[1-9])\.(?=\s)', content))
        if [int(mark[1]) for mark in markers] != list(range(1, 21)) or markers[0].start() != 0:
            raise ValueError('unexpected slot numbering: ' + list_)
        for i, start in enumerate(markers):
            end = markers[i+1].start() if i < len(markers)-1 else len(content)
            slots[start[1]][field] = content[start.end():end].strip()
        return {'id': id_, 'kind': 'slots', 'list': list_}

    def free_names(prefix, lines):
        # Keep any inline heading (e.g. a title ending with ':') separate from
        # the names after it, so an editor need not rewrite the heading.
        blocks, pending = [], []
        for line in lines:
            lead, colon, rest = line.partition(':')
            if colon:
                if pending:
                    blocks.append(block(f'{prefix}-{len(blocks)}', pending, 'names'))
                blocks.append(block(f'{prefix}-{len(blocks)}', lead + colon))
                pending = [rest.lstrip()] if rest.strip() else []
            else:
                pending.append(line)
        if pending:
            blocks.append(block(f'{prefix}-{len(blocks)}', pending, 'names'))
        return blocks

    opening, colon, opening_names = one[0].partition(':')
    if not colon:
        raise ValueError('expected introductory prayer followed by a name list')
    sections = [
        {'slava': 1, 'blocks': [
            block('opening', opening + colon),
            block('opening-names', [opening_names.lstrip(), *one[1:5]], 'names'),
            block('opening-prayers', one[5:20]),
        ]},
        {'slava': 2, 'blocks': [
            block('health-prayer', one[20]),
            slot_block('reader-roster', 'roster', 'displayName', one[21:25]),
            *free_names('other-health', one[25:35]),
            slot_block('reader-health', 'health', 'health', [*one[35:], *two]),
            block('part-2-1', three[:9]),
        ]},
        {'slava': 3, 'blocks': [
            block('repose-prayer', three[9]),
            *free_names('other-repose', three[10:31]),
            slot_block('reader-repose', 'repose', 'repose', [*three[31:], *four[:18]]),
            block('closing-prayer', four[18:]),
        ]},
    ]

    # A conversion is only usable if it retains every token in PDF reading order.
    fields = {'roster': 'displayName', 'health': 'health', 'repose': 'repose'}
    reconstructed = []
    for section in sections:
        for item in section['blocks']:
            if item['kind'] == 'slots':
                reconstructed.extend(f'{n}. {slot[fields[item["list"]]]}' for n, slot in slots.items())
            else:
                reconstructed.append(item['text'])
    if ' '.join(' '.join(reconstructed).split()) != ' '.join(word for page in pages for line in page for word in line.split()):
        raise ValueError('document did not round-trip exactly (ignoring whitespace)')
    return {'title': 'Полный помин · 2026', 'sections': sections, 'readerNames': slots}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('pdf', type=Path, help='the original private PDF')
    parser.add_argument('output', type=Path, help='new JSON outside the repository')
    args = parser.parse_args()
    repository = Path(__file__).resolve().parents[2]
    output = args.output.resolve()
    if output == repository or repository in output.parents:
        parser.error('the private output must stay outside the repository')
    try:
        document = convert(extract(args.pdf))
        payload = json.dumps(document, ensure_ascii=False, indent=2) + '\n'
        with os.fdopen(os.open(args.output, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600), 'w', encoding='utf-8') as file:
            file.write(payload)
    except (OSError, ValueError, subprocess.CalledProcessError) as error:
        print(f'Cannot prepare import ({type(error).__name__}). Check the 2026 source and use a new output path.', file=sys.stderr)
        return 1
    print('Prepared a private import: 3 Slavas, 20 slots, source text order verified.')
    return 0


if __name__ == '__main__':
    raise SystemExit(main())
