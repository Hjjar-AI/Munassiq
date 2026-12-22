"""The words of a notification: which event or listing, when, and what to do about it.

Push and email share these sentences, so both name the event and any deadline.
"""
from core import dates
from catalog.models import Item, Occurrence
from .models import Announcement

# Used when the event or listing has already been removed.
GENERIC = {
    'reminder': ('تذكير بموعد فعالية', 'Event reminder'),
    'event.cancelled': ('أُلغيت الفعالية', 'Event cancelled'),
    'event.deleted': ('حُذفت الفعالية', 'Event removed'),
    'event.rescheduled': ('تغيّر موعد الفعالية', 'Event rescheduled'),
    'waitlist.promoted': ('أصبح لك مقعد في الفعالية', 'You have a seat'),
    'registration.registered': ('تأكيد التسجيل', 'Registration confirmed'),
    'registration.waitlisted': ('أُضيف اسمك إلى قائمة الانتظار', 'You are on the waitlist'),
    'registration.pending_reconfirm': ('أكّد حضورك', 'Please reconfirm'),
    'registration.cancelled': ('أُلغي تسجيلك', 'Registration cancelled'),
    'registration.expired': ('انتهت مهلة تأكيد الحضور', 'Your seat was released'),
    'registration.removed': ('أُزيل تسجيلك', 'Your registration was removed'),
    'item.approved': ('نُشر المحتوى', 'Published'),
    'item.rejected': ('لم يُقبل المحتوى', 'Not approved'),
    'item.hide': ('أُخفي المحتوى', 'Hidden by a moderator'),
    'item.unhide': ('أُلغي إخفاء المحتوى', 'No longer hidden'),
    'item.delete': ('حُذف المحتوى', 'Deleted by a moderator'),
    'item.restore': ('استُعيد المحتوى', 'Restored'),
    'item.moderator_edit': ('عدّل مشرف المحتوى', 'Edited by a moderator'),
    'organizer.warning': ('تنبيه من المشرفين', 'Notice from the moderators'),
    'organizer_request.approved': ('أصبحت منظّماً', 'You are now an organizer'),
    'organizer_request.rejected': ('لم يُقبل طلب صفة المنظّم', 'Organizer application not approved'),
    'event.followed': ('فعالية جديدة من متابعاتك', 'New event from your follows'),
    'event.digest': ('فعاليات جديدة من متابعاتك', 'New events from your follows'),
}
# Heading placed before a name, short enough to survive a truncated notification title.
NAMED = {
    'reminder': ('تذكير', 'Reminder'), 'event.cancelled': ('أُلغيت', 'Cancelled'), 'event.deleted': ('حُذفت', 'Removed'),
    'event.rescheduled': ('موعد جديد', 'New time'), 'waitlist.promoted': ('لديك مقعد', 'You have a seat'),
    'registration.registered': ('تأكيد التسجيل', 'Registered'), 'registration.waitlisted': ('قائمة الانتظار', 'Waitlisted'),
    'registration.pending_reconfirm': ('أكّد حضورك', 'Please reconfirm'), 'registration.cancelled': ('أُلغي تسجيلك', 'Registration cancelled'),
    'registration.expired': ('أُلغي حجز مقعدك', 'Seat released'), 'registration.removed': ('أُزيل تسجيلك', 'Registration removed'),
    'item.approved': ('نُشر', 'Published'), 'item.rejected': ('لم يُقبل', 'Not approved'), 'item.hide': ('أُخفي', 'Hidden'),
    'item.unhide': ('أُلغي إخفاء', 'No longer hidden'), 'item.delete': ('حُذف', 'Deleted'), 'item.restore': ('استُعيد', 'Restored'),
    'item.moderator_edit': ('عدّله مشرف', 'Edited by a moderator'), 'organizer.warning': ('تنبيه بخصوص', 'Notice about'),
    'event.followed': ('فعالية جديدة', 'New event'),
}
OPEN = ('افتح التطبيق للاطلاع على التفاصيل.', 'Open the app for details.')


def subject(notice):
    """The occurrence (if any) and content a notice is about, as currently stored."""
    occurrence = Occurrence.objects.select_related('event__published_revision', 'revision').filter(
        pk=notice.metadata.get('occurrence_id')).first()
    item = occurrence.event if occurrence else Item.objects.select_related('published_revision', 'proposed_revision').filter(
        pk=notice.metadata.get('item_id')).first()
    if not item:
        return None, None, {}
    revision = (occurrence.revision or item.published_revision) if occurrence else (item.proposed_revision or item.published_revision)
    return occurrence, item, revision.payload if revision else {}


def place(payload, language):
    parts = [payload['address']] if payload.get('address') else []
    if payload.get('mode') in ('online', 'both'):
        parts.append('عبر الإنترنت' if language == 'ar' else 'online')
    return ' · '.join(parts)


def when(occurrence, language, user_zone):
    """Event-local time. The zone is named whenever the reader's own clock differs."""
    text = dates.span(occurrence.starts_at, occurrence.ends_at, occurrence.time_zone, language)
    if not user_zone or dates.differs(occurrence.starts_at, occurrence.time_zone, user_zone):
        text += f' ({dates.zone_label(occurrence.time_zone, language)})'
    return text


def compose(notice, language, user_zone=None, digest=()):
    """Return (title, body) for one reader. `digest` holds the titles of still-eligible events."""
    arabic, data, kind = language == 'ar', notice.metadata, notice.kind
    say = lambda ar, en: ar if arabic else en
    if kind == 'announcement':
        row = Announcement.objects.get(pk=data['announcement_id'])
        return (row.title_ar, row.body_ar) if arabic else (row.title_en, row.body_en)
    if kind == 'registration.cancelled' and data.get('reason') == 'reconfirm.expired':
        kind = 'registration.expired'
    occurrence, item, payload = subject(notice)
    name = payload.get('title') or payload.get('name') or ''
    title = say(*GENERIC.get(kind, ('مُنسِّق', 'Munassiq')))
    if name and kind in NAMED:
        title = f'{say(*NAMED[kind])}: {name}'
    time = when(occurrence, language, user_zone) if occurrence else ''
    reason = str(data.get('reason') or '').strip()
    because = say(f'السبب: {reason}', f'Reason: {reason}') if reason else ''
    note = say(f'ملاحظة: {reason}', f'Note: {reason}') if reason else ''
    body = {
        'reminder': ' · '.join(filter(None, [time, place(payload, language)])),
        'event.cancelled': say(f'لن تُقام في موعدها: {time}.', f'It will not take place on {time}.') if time else '',
        'event.deleted': say('أُزيلت الفعالية وأُلغي تسجيلك فيها.', 'The event was removed and your registration was cancelled.'),
        'waitlist.promoted': say(f'انتقلت من قائمة الانتظار وأصبح مقعدك مؤكداً. {time}', f'You moved up from the waitlist and your seat is confirmed. {time}').strip(),
        'registration.registered': time,
        'registration.waitlisted': say('اكتملت المقاعد. ستصلك رسالة إذا توفر لك مقعد.', 'The event is full. You will hear from us if a seat opens.'),
        'registration.cancelled': time,
        'registration.expired': say('لم تؤكد حضورك في الوقت المحدد، فأُلغي تسجيلك. يمكنك التسجيل مجدداً إن بقيت مقاعد.',
            'You did not reconfirm in time, so your registration was cancelled. You can register again if seats are left.'),
        'registration.removed': because,
        'item.approved': note or say('تمت الموافقة، وهو الآن ظاهر للجميع.', 'It was approved and everyone can now see it.'),
        'item.rejected': because or say('افتحه لتعديله وإرساله مجدداً.', 'Open it to make changes and send it again.'),
        'item.hide': say('أخفاه أحد المشرفين، ولم يعد ظاهراً للزوار.', 'A moderator hid it. Visitors can no longer see it.'),
        'item.unhide': say('أعاده أحد المشرفين إلى حالته السابقة.', 'A moderator returned it to its previous state.'),
        'item.delete': say('حذفه أحد المشرفين. يمكن استعادته خلال ثلاثة أيام.', 'A moderator deleted it. It can be restored for three days.'),
        'item.restore': say('أعاده أحد المشرفين.', 'A moderator restored it.')
            + (say(' لم تعد التسجيلات السابقة قائمة.', ' Earlier registrations were not restored.') if item and item.kind == 'event' else ''),
        'item.moderator_edit': say('نُشر التعديل مباشرة. افتحه للاطلاع عليه.', 'The change is already live. Open it to check.'),
        'organizer.warning': reason,
        'organizer_request.approved': say('يمكنك الآن إضافة الفعاليات ونقاط الخدمة من «محتواي».', 'You can now add events and service points under My items.'),
        'organizer_request.rejected': because or say('يمكنك إرسال طلب جديد.', 'You can send a new application.'),
        'event.followed': ' · '.join(filter(None, [first_date(item, language, user_zone), place(payload, language)])),
        'event.digest': titles(digest, language),
    }.get(kind, '')
    if kind in ('event.rescheduled', 'registration.pending_reconfirm') and occurrence:
        body = say(f'الموعد الجديد: {time}. ', f'It is now {time}. ') + follow_up(data, occurrence, language)
    return title, body or say(*OPEN)


def follow_up(data, occurrence, language):
    """What a new date means for this person's seat."""
    arabic, deadline = language == 'ar', data.get('reconfirm_deadline')
    if data.get('state') == 'waitlisted':
        return 'ما زلت في قائمة الانتظار.' if arabic else 'You are still on the waitlist.'
    if data.get('state') == 'pending_reconfirm' and deadline:
        limit = dates.moment(deadline, occurrence.time_zone, language)
        return (f'أكّد حضورك قبل {limit}، وإلا انتقل مقعدك إلى شخص آخر.' if arabic
            else f'Reconfirm before {limit}, or your seat goes to someone else.')
    return 'مقعدك محفوظ.' if arabic else 'Your seat is kept.'


def first_date(item, language, user_zone):
    from django.utils import timezone
    row = item.occurrences.filter(starts_at__gt=timezone.now(), cancelled_at=None).order_by('starts_at').first() if item else None
    return when(row, language, user_zone) if row else ''


def titles(names, language):
    # Isolates stop an English title from reordering the Arabic ones around it.
    shown = [f'\u2068{name}\u2069' for name in names[:3]]
    text = ('، ' if language == 'ar' else ', ').join(shown)
    if len(names) > 3:
        text += f' و{len(names)-3} أخرى' if language == 'ar' else f' and {len(names)-3} more'
    return text
