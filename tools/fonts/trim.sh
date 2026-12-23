#!/bin/sh
# Trims the Sofia Sans fonts to the letters and features the app uses: Latin, Cyrillic and
# punctuation, with kerning and tabular digits. Anything else is drawn with the phone's own font.
#   pip install fonttools
#   tools/fonts/trim.sh <full font.ttf> <font for the app.ttf>
set -e
pyftsubset "$1" --output-file="$2" \
  --unicodes="U+0020-017F,U+0218-021B,U+02C6-02DD,U+0300-0304,U+0306-030C,U+0400-045F,U+0490-0491,U+2000-206F,U+2070-209C,U+20AC,U+2116,U+2122,U+2190-2199,U+2202-22F2" \
  --layout-features="ccmp,locl,calt,liga,kern,mark,mkmk,tnum,lnum,pnum,case" \
  --name-IDs="*" --notdef-outline --no-hinting
