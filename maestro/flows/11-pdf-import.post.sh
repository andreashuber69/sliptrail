#!/usr/bin/env bash
# Throwaway probe for #205.
adb logcat -d -s PdfDiag | cut -c1-260
