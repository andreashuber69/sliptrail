#!/usr/bin/env bash
# What the ECB published for the two days, from the service the app asks (the request carries a date and two currency codes), as the
# app shows 100.00 CHF in EUR. The Sunday has no rate of its own: the service answers with the Friday's.
expected() {
  curl -fsS --max-time 30 "https://api.frankfurter.dev/v2/providers/ecb/rate/CHF/EUR?date=$1" | python3 -c '
import json, sys
from decimal import Decimal, ROUND_HALF_UP
answer = json.load(sys.stdin, parse_float=Decimal)
assert answer["base"] == "CHF" and answer["quote"] == "EUR", answer
print(answer["date"], (answer["rate"] * 100).quantize(Decimal("0.01"), ROUND_HALF_UP))'
}
read -r friday_date friday < <(expected 2026-11-20) || exit 1
read -r sunday_date sunday < <(expected 2026-11-22) || exit 1
echo "The service says: $friday on $friday_date for the Friday, $sunday on $sunday_date for the Sunday"
[ "$friday_date" = 2026-11-20 ] && [ "$sunday_date" = "$friday_date" ] || { echo "Not the days that the flow expects"; exit 1; }
total=$(python3 -c "from decimal import Decimal; print(Decimal('$friday') + Decimal('$sunday'))")
run_maestro -e "AMOUNT=$friday" -e "TOTAL=$total" "$root/maestro/rates/live-rate-2.yaml"
