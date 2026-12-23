"""Private registrant exports with Unicode/Arabic support and CSV formula protection."""
import csv
import io
import re
from pathlib import Path
from zoneinfo import ZoneInfo
from django.conf import settings
from django.http import HttpResponse
from django.utils.http import content_disposition_header
from django.utils.translation import get_language
from core import dates
from rest_framework.exceptions import APIException, PermissionDenied, ValidationError
from .models import Registration
from .services import is_reviewer


def require_registrant_access(actor, occurrence):
    if actor.has_role('admin') or (actor.has_role('organizer') and occurrence.event.owner_id == actor.pk):
        return
    owner = occurrence.event.owner
    stewardship = owner is None or not owner.is_active or not owner.has_role('organizer')
    if is_reviewer(actor) and stewardship:
        return
    raise PermissionDenied('Only the organizer, admin or authorized steward can access registrants.')


def registrants(occurrence, state=None):
    states = ['registered', 'pending_reconfirm']
    if state is not None:
        if state not in ['registered', 'pending_reconfirm', 'waitlisted']:
            raise ValidationError({'state': 'Choose registered, pending_reconfirm or waitlisted.'})
        states = [state]
    return Registration.objects.filter(occurrence=occurrence, state__in=states).select_related('user').order_by('queued_at', 'pk')


def safe_csv(value):
    # Spreadsheets must treat user-supplied names/emails as text, never formulas.
    return "'"+value if value.lstrip().startswith(('=', '+', '-', '@')) else value


def heading(occurrence, waitlist):
    """Event title, date and list name, in the language of the person exporting."""
    arabic = (get_language() or 'ar').startswith('ar')
    language = 'ar' if arabic else 'en'
    title = (occurrence.revision or occurrence.event.published_revision or occurrence.event.proposed_revision).payload['title']
    moment = dates.span(occurrence.starts_at, occurrence.ends_at, occurrence.time_zone, language)
    names = ('قائمة الانتظار', 'Waitlist') if waitlist else ('المسجلون', 'Registrants')
    return title, f'{moment} ({dates.zone_label(occurrence.time_zone, language)})', names[0 if arabic else 1]


def attachment(content, content_type, occurrence, waitlist, extension):
    title, _, name = heading(occurrence, waitlist)
    # Drop characters that Windows and phones refuse in file names, and control characters.
    safe = ' '.join(re.sub(r'[\x00-\x1f<>:"/\\|?*]', ' ', title).split())[:80].strip(' .') or 'Munassiq'
    day = occurrence.starts_at.astimezone(ZoneInfo(occurrence.time_zone)).date().isoformat()
    response = HttpResponse(content, content_type=content_type)
    response['Content-Disposition'] = content_disposition_header(True, f'{safe} - {day} - {name}.{extension}')
    response['Cache-Control'] = 'no-store'
    return response


def export_csv(rows, occurrence, waitlist=False):
    stream = io.StringIO(newline='')
    writer = csv.writer(stream)
    writer.writerow(['name', 'email'])
    for row in rows:
        writer.writerow([safe_csv(row.user.name), safe_csv(row.user.email)])
    return attachment('\ufeff'+stream.getvalue(), 'text/csv; charset=utf-8', occurrence, waitlist, 'csv')


def export_pdf(rows, occurrence, waitlist=False):
    from reportlab.pdfgen import canvas
    from reportlab.pdfbase import pdfmetrics
    from reportlab.pdfbase.ttfonts import TTFont
    from bidi.algorithm import get_display
    import arabic_reshaper
    font_path = Path(settings.EXPORT_FONT_PATH) if settings.EXPORT_FONT_PATH else None
    if not font_path or not font_path.is_file():
        error = APIException('PDF export is currently unavailable. Contact the administrator.')
        error.status_code = 503
        raise error
    # Font names include the configured path so a deployment change cannot reuse a stale font.
    import hashlib
    font_name = 'Directory-'+hashlib.sha256(str(font_path).encode()).hexdigest()[:16]
    if font_name not in pdfmetrics.getRegisteredFontNames():
        pdfmetrics.registerFont(TTFont(font_name, str(font_path)))
    stream = io.BytesIO()
    document = canvas.Canvas(stream, pagesize=(595, 842))
    title, moment, name = heading(occurrence, waitlist)
    document.setTitle(f'{title} - {name}')

    def header():
        """Name the event on every page and return the position of the first row."""
        y = 800
        for text, size in ((title, 14), (f'{name} · {moment}', 11)):
            for line in list(wrapped(text, size=size))[:3]:
                document.setFont(font_name, size)
                document.drawString(36, y, line)
                y -= size+6
        document.line(36, y+4, 559, y+4)
        return y-14

    def wrapped(value, max_width=520, size=11):
        line = ''
        for char in ' '.join(value.split()):
            candidate = line+char
            shaped = get_display(arabic_reshaper.reshape(candidate))
            if line and pdfmetrics.stringWidth(shaped, font_name, size) > max_width:
                yield get_display(arabic_reshaper.reshape(line))
                line = char
            else:
                line = candidate
        if line:
            yield get_display(arabic_reshaper.reshape(line))

    y = header()
    for row in rows:
        for value in (row.user.name, row.user.email):
            for line in wrapped(value):
                if y < 50:
                    document.showPage()
                    y = header()
                document.setFont(font_name, 11)
                document.drawString(36, y, line)
                y -= 16
        y -= 10
    document.save()
    return attachment(stream.getvalue(), 'application/pdf', occurrence, waitlist, 'pdf')
