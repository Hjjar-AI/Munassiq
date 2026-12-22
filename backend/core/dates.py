"""Event times in words, shared by the website, push text, email and exports.

Ranges are spelled out ("من … إلى …") rather than joined with a dash, because a
dash between Arabic and numbers is reordered by right-to-left text layout.
"""
from datetime import datetime
from zoneinfo import ZoneInfo, ZoneInfoNotFoundError
from django.utils import translation
from django.utils.formats import date_format

ZONES = {'Asia/Damascus': ('توقيت دمشق', 'Damascus time'), 'UTC': ('التوقيت العالمي', 'UTC')}


def parse(value):
    """Accept the datetimes and ISO strings that the API returns side by side."""
    return datetime.fromisoformat(value.replace('Z', '+00:00')) if isinstance(value, str) else value


def zone(name):
    try:
        return ZoneInfo(name or 'UTC')
    except (ValueError, ZoneInfoNotFoundError):
        return ZoneInfo('UTC')


def zone_label(name, language):
    if name in ZONES:
        return ZONES[name][0 if language == 'ar' else 1]
    return (name or 'UTC').replace('_', ' ')


def _write(moment, pattern, language):
    with translation.override(language):
        return date_format(moment, pattern)


def day(value, zone_name, language):
    return _write(parse(value).astimezone(zone(zone_name)), 'l j F Y', language)


def clock(value, zone_name, language):
    # A no-break space keeps "6:00 م" on one line.
    return _write(parse(value).astimezone(zone(zone_name)), 'g:i A', language).replace(' ', '\u00a0')


def moment(value, zone_name, language):
    separator = '، ' if language == 'ar' else ', '
    return day(value, zone_name, language)+separator+clock(value, zone_name, language)


def span(start, end, zone_name, language):
    """One readable range; the date is not repeated when both ends share it."""
    first, last = (parse(value).astimezone(zone(zone_name)) for value in (start, end))
    if first.date() != last.date():
        opening, closing = moment(start, zone_name, language), moment(end, zone_name, language)
        return f'من {opening} إلى {closing}' if language == 'ar' else f'{opening} to {closing}'
    opening, closing = clock(start, zone_name, language), clock(end, zone_name, language)
    times = f'من {opening} إلى {closing}' if language == 'ar' else f'{opening} to {closing}'
    return day(start, zone_name, language)+('، ' if language == 'ar' else ', ')+times


def differs(value, first, second):
    """True when two zones show different clock times at this moment."""
    instant = parse(value)
    return instant.astimezone(zone(first)).utcoffset() != instant.astimezone(zone(second)).utcoffset()
