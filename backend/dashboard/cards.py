"""One builder per dashboard section, so pages show words and dates instead of raw API fields.

A card is a dict for `card.html`: title, url, badge, tone, when, facts, text, note, links.
"""
from datetime import timedelta
from django.urls import reverse
from django.utils import timezone
from accounts.models import OrganizerRequest, User
from catalog.models import Category, City, Country, Currency, Item
from catalog.presentation import occurrence_data
from core import dates
from .bridge import call, values
from .labels import CHOICES, TONES, audited, choice, label
from .pages import allowed, go, link, named, reader_zone, t

# The dashboard and both apps show a Saturday-first week; the API counts from Monday.
WEEK = [5, 6, 0, 1, 2, 3, 4]
DAYS = [('الاثنين', 'Monday'), ('الثلاثاء', 'Tuesday'), ('الأربعاء', 'Wednesday'), ('الخميس', 'Thursday'),
    ('الجمعة', 'Friday'), ('السبت', 'Saturday'), ('الأحد', 'Sunday')]


def badge(request, state):
    return {'badge': choice(state, request.dashboard_language), 'tone': TONES.get(state, '')}


def when(request, row):
    """One date in words. The page script drops the zone note for readers whose clock matches."""
    language = request.dashboard_language
    return {'text': dates.span(row['starts_at'], row['ends_at'], row['time_zone'], language),
        'zone': dates.zone_label(row['time_zone'], language), 'zone_name': row['time_zone'],
        'starts': dates.parse(row['starts_at']).isoformat()}


def moment(request, value, zone=None):
    zone = zone or reader_zone(request)
    return dates.moment(value, zone, request.dashboard_language)


def place(request, payload):
    parts = [payload['address']] if payload.get('address') else []
    if payload.get('mode') in ('online', 'both'):
        parts.append(choice('online', request.dashboard_language))
    return ' · '.join(parts)


def title_of(payload):
    return payload.get('title') or payload.get('name') or ''


def upcoming(rows):
    now = timezone.now()
    return [row for row in rows if not row['cancelled'] and dates.parse(row['ends_at']) > now]


def main_date(rows):
    """The date people mean: the next one still ahead, or else the most recent."""
    ahead = upcoming(rows)
    return ahead[0] if ahead else (rows[-1] if rows else None)


def counted(number, one, two, few, many):
    """The Arabic noun for a count: one and two are words, 3 to 10 take the plural, the rest the singular."""
    return one if number == 1 else two if number == 2 else f'{number} {few if 3 <= number % 100 <= 10 else many}'


def more_dates(request, rows):
    count = len(upcoming(rows))-1
    if count < 1:
        return []
    return [(t(request, 'مواعيد أخرى', 'More dates'),
        t(request, counted(count, 'موعد لاحق واحد', 'موعدان لاحقان', 'مواعيد لاحقة', 'موعداً لاحقاً'), f"{count} later date{'' if count == 1 else 's'}"))]


UNITS = [(10080, ('أسبوع', 'أسبوعين', 'أسابيع', 'أسبوعاً'), 'week'), (1440, ('يوم', 'يومين', 'أيام', 'يوماً'), 'day'),
    (60, ('ساعة', 'ساعتين', 'ساعات', 'ساعة'), 'hour'), (1, ('دقيقة', 'دقيقتين', 'دقائق', 'دقيقة'), 'minute')]


def offset_text(request, minutes):
    """A reminder offset in words, e.g. one day before."""
    size, arabic, english = next(unit for unit in UNITS if minutes % unit[0] == 0)
    count = minutes//size
    return t(request, 'قبل '+counted(count, *arabic), f"{count} {english}{'' if count == 1 else 's'} before")


def price(request, payload):
    if payload.get('price') is None:
        return ''
    row = Currency.objects.filter(pk=payload.get('currency_id')).first()
    amount = str(payload['price'])
    return f"{amount.rstrip('0').rstrip('.') if '.' in amount else amount} {named(request, row) if row else ''}".strip()


def proposed_date(payload):
    """An unpublished event has no dates of its own yet, only the start its organizer entered."""
    if not payload.get('starts_at'):
        return None
    start = dates.parse(payload['starts_at'])
    return {'starts_at': start, 'ends_at': start+timedelta(minutes=payload['duration_minutes']), 'time_zone': payload['time_zone']}


def event(request, row):
    rows, payload = row.get('occurrences') or [], row['payload']
    if not rows and proposed_date(payload):
        return {'title': title_of(payload), 'url': reverse('dashboard:detail', args=['event', row['id']]),
            'when': when(request, proposed_date(payload)), 'facts': event_facts(request, payload)}
    first = main_date(rows)
    card = {'title': title_of(payload), 'url': reverse('dashboard:detail', args=['event', row['id']]),
        'when': when(request, first) if first else None,
        'facts': event_facts(request, payload)+more_dates(request, rows)}
    if first and first['cancelled']:
        card.update(badge(request, 'cancelled'))
    elif first and first['archived']:
        card.update(badge(request, 'archived'))
    elif first and not upcoming(rows):
        card.update(badge=t(request, 'انتهت', 'Finished'))
    elif first and not any(value['registration_open'] for value in upcoming(rows)):
        card.update(badge(request, 'closed'))
    return card


def event_facts(request, payload):
    facts = [(t(request, 'المكان', 'Place'), place(request, payload)), (label('speaker_name', request.dashboard_language), payload.get('speaker_name'))]
    return [fact for fact in facts if fact[1]]


def service(request, row):
    payload = row['payload']
    card = {'title': title_of(payload), 'url': reverse('dashboard:detail', args=['service', row['id']]),
        'facts': [fact for fact in [(label('type', request.dashboard_language), choice(payload.get('type', ''), request.dashboard_language)),
            (label('address', request.dashboard_language), payload.get('address')),
            (label('price', request.dashboard_language), price(request, payload))] if fact[1]]}
    if payload.get('hours'):
        card.update(badge=t(request, 'مفتوح الآن', 'Open now') if row.get('open_now') else t(request, 'مغلق الآن', 'Closed now'),
            tone='good' if row.get('open_now') else '')
    return card


def item(request, row):
    return (event if row['kind'] == 'event' else service)(request, row)


def with_state(request, row):
    """Review state, except that a published event which is over or cancelled says so instead."""
    card = item(request, row)
    if row['status'] != 'approved' or row['kind'] == 'service' or not card.get('badge'):
        card.update(badge(request, row['status']))
    return card


def owned(request, row):
    """My items: the state, any reviewer feedback, and what can be done next."""
    card = with_state(request, row)
    card['note'] = '\n'.join(filter(None, [
        t(request, 'سبب عدم القبول: ', 'Why it was not approved: ')+row['rejection_reason'] if row.get('rejection_reason') else '',
        t(request, 'تنبيه من المشرفين: ', 'Notice from the moderators: ')+row['warning'] if row.get('warning') else '']))
    if row['status'] not in ('hidden', 'soft_deleted') and not row.get('locked'):
        card['links'] = [go(request, 'تعديل', 'Edit', 'item-edit', row['kind'], row['id'])]
    return card


def reviewed(request, row):
    card = with_state(request, row)
    card['facts'] = [(t(request, 'النوع', 'Type'), choice(row['kind'], request.dashboard_language))]+card['facts']
    if row.get('reviewer_name'):
        card['facts'].append((t(request, 'المراجع', 'Reviewer'), row['reviewer_name']))
    if row.get('duplicate_flag'):
        card['note'] = t(request, 'يوجد محتوى باسم مشابه.', 'Another item has a similar name.')
    card['url'] = reverse('dashboard:review', args=[row['id']])
    return card


def registration_state(request, record, row):
    """What one person's registration means now, with only the actions that can work."""
    state, language, now = record['state'], request.dashboard_language, timezone.now()
    ahead = not row['cancelled'] and dates.parse(row['starts_at']) > now
    cutoff = dates.parse(row['starts_at'])-timedelta(minutes=row['cancellation_cutoff_minutes'])
    result = {**badge(request, state), 'note': '', 'links': []}
    if state == 'pending_reconfirm':
        limit = dates.parse(record['reconfirm_deadline'])
        text = dates.moment(limit, row['time_zone'], language)
        result['note'] = t(request, f'تغيّر الموعد. أكّد حضورك قبل {text}، وإلا انتقل مقعدك إلى شخص آخر.',
            f'The date changed. Reconfirm before {text}, or your seat goes to someone else.')
        if ahead and now < limit:
            result['links'] = [link(request, 'reconfirm', record['id'], True, style='primary'),
                link(request, 'cancel-registration', record['id'], True)]
    elif state == 'waitlisted':
        result['note'] = t(request, 'اكتملت المقاعد. سنخبرك إذا توفر لك مقعد.', 'The event is full. We will tell you if a seat opens.')
        if ahead and now < cutoff:
            result['links'] = [link(request, 'cancel-registration', record['id'], True, t(request, 'مغادرة قائمة الانتظار', 'Leave the waitlist'))]
    elif state == 'registered' and ahead:
        result['note'] = t(request, 'مقعدك محفوظ.', 'Your seat is confirmed.')
        if now < cutoff:
            result['links'] = [link(request, 'cancel-registration', record['id'], True)]
        else:
            result['note'] += t(request, ' انتهت مهلة إلغاء التسجيل.', ' It is too late to cancel.')
    return result


def registration(request, row):
    occurrence = row['occurrence']
    state = registration_state(request, row, occurrence)
    reasons = {'reconfirm.expired': t(request, 'لم تؤكد حضورك في الوقت المحدد، فأُلغي تسجيلك.', 'You did not reconfirm in time, so your registration was cancelled.'),
        'event.cancelled': t(request, 'أُلغيت الفعالية.', 'The event was cancelled.'),
        'event.deleted': t(request, 'أُزيلت الفعالية.', 'The event was removed.'),
        'organizer.removed': t(request, 'أزال المنظّم تسجيلك. السبب: ', 'The organizer removed your registration. Reason: ')+row['removal_reason']}
    card = {'title': row['title'], 'when': when(request, occurrence), **state,
        'facts': [fact for fact in [(t(request, 'المكان', 'Place'), place(request, row))] if fact[1]],
        'note': reasons.get(row['cancel_reason'], state['note'])}
    if row['available']:
        card['url'] = reverse('dashboard:occurrence', args=[row['occurrence_id']])
    if row['state'] != 'cancelled' and not row['upcoming']:
        card.update(badge=t(request, 'انتهت', 'Finished'), tone='', note='')
    return card


def application(request, row):
    """An organizer application, for its reviewers."""
    state, record = row['status'], OrganizerRequest.objects.filter(pk=row['id']).first()
    mine = bool(record and record.locked and record.reviewer_id == request.dashboard_user.pk)
    links = [link(request, 'organizer-decision', row['id'], style='primary') if mine else None,
        link(request, 'organizer-claim', row['id'], True) if not row['locked'] else None,
        go(request, 'عرض الإثبات الخاص', 'View private credential', 'download', 'credential', row['id']),
        link(request, 'organizer-unlock', row['id'], True) if row['locked'] else None]
    return {**requested(request, row), 'title': row['name'], **badge(request, state), 'links': links}


def requested(request, row):
    """The applicant's own view of the same application."""
    language = request.dashboard_language
    facts = [(label('workplace', language), row['workplace']), (label('reason', language), row['reason']),
        (t(request, 'أُرسل في', 'Sent'), moment(request, row['created_at'])),
        (t(request, 'المراجع', 'Reviewer'), row.get('reviewer_name'))]
    state = {'badge': t(request, 'مقبول', 'Approved'), 'tone': 'good'} if row['status'] == 'approved' else badge(request, row['status'])
    return {'title': row['name'], **state, 'facts': [fact for fact in facts if fact[1]],
        'note': t(request, 'ملاحظة المراجع: ', 'Reviewer note: ')+row['decision_reason'] if row.get('decision_reason') else ''}


def report(request, row):
    record = Item.objects.select_related('published_revision', 'proposed_revision').filter(pk=row['item_id']).first()
    revision = (record.published_revision or record.proposed_revision) if record else None
    return {'title': title_of(revision.payload) if revision else t(request, 'محتوى محذوف', 'Deleted item'),
        'badge': choice(row['reason'], request.dashboard_language), 'tone': 'warn', 'text': row['text'],
        'links': [link(request, 'resolve', row['id'], style='primary'),
            go(request, 'عرض المحتوى', 'View item', 'review', record.pk) if record else None]}


def note(request, row):
    return {'title': moment(request, row['created_at']), 'text': row['text']}


def account(request, row):
    language = request.dashboard_language
    record = User.objects.filter(pk=row['id']).first()
    banned = bool(record and not record.is_active)
    roles = [role for role in row['roles'] if role != 'regular']
    facts = [(t(request, 'البريد مؤكد', 'Email verified'), t(request, 'نعم', 'Yes') if row['email_verified'] else t(request, 'لا', 'No')),
        (t(request, 'الصلاحيات', 'Roles'), t(request, '، ', ', ').join(choice(role, language) for role in roles or ['regular']))]
    return {'title': row['name'], 'text': row['email'], 'facts': facts, 'badge': t(request, 'محظور', 'Banned') if banned else '', 'tone': 'bad',
        'links': [link(request, 'roles', row['id']),
            link(request, 'ban', row['id'], text=t(request, 'إلغاء الحظر', 'Unban') if banned else t(request, 'حظر', 'Ban'), style='' if banned else 'danger'),
            link(request, 'delete-user', row['id'], True)]}


def entry(request, row):
    language = request.dashboard_language
    actor = User.objects.filter(pk=row['actor_id']).first() if row['actor_id'] else None
    facts = [(t(request, 'المنفّذ', 'By'), actor.name if actor else t(request, 'النظام أو حساب محذوف', 'System or a deleted account')),
        (t(request, 'الوقت', 'Time'), moment(request, row['created_at']))]
    if row['target_id']:
        facts.append((t(request, 'رقم السجل', 'Record number'), row['target_id']))
    facts += [(label(key, language), choice(value, language) if str(value) in CHOICES else value) for key, value in (row['metadata'] or {}).items()]
    return {'title': audited(row['action'], language), 'facts': facts}


def announcement(request, row):
    language = request.dashboard_language
    ended = dates.parse(row['expires_at']) <= timezone.now()
    places = [named(request, record) for model, key in ((Country, 'country_id'), (City, 'city_id'))
        for record in model.objects.filter(pk=row.get(key))] if row.get('country_id') else []
    return {'title': row['title_'+language], 'text': row['body_'+language],
        'badge': t(request, 'انتهى', 'Ended') if ended else t(request, 'ظاهر الآن', 'Showing now'), 'tone': '' if ended else 'good',
        'facts': [(label('audience', language), ' · '.join([choice(row['audience'], language), *places])),
            (t(request, 'أُرسل في', 'Sent'), moment(request, row['created_at'])),
            (t(request, 'ينتهي في', 'Ends'), moment(request, row['expires_at']))]}


def category(request, row):
    followed = row['id'] in request.followed_categories
    links = [go(request, 'الفعاليات', 'Events', 'section', 'events', query=f"?category={row['id']}"),
        go(request, 'نقاط الخدمة', 'Services', 'section', 'services', query=f"?category={row['id']}"),
        link(request, 'unfollow-category' if followed else 'follow-category', row['id'], True, style=''), link(request, 'edit-category', row['id'])]
    return {'title': named(request, row), 'badge': t(request, 'تتابعه', 'Following') if followed else '', 'tone': 'good',
        'note': '' if row['active'] else t(request, 'غير متاح للاختيار حالياً.', 'Not available for selection.'), 'links': links}


def city(request, row):
    language, other = request.dashboard_language, 'en' if request.dashboard_language == 'ar' else 'ar'
    facts = [(label('name_'+other, language), row['name_'+other]), (label('region_'+language, language), row['region_'+language]),
        (label('district_'+language, language), row['district_'+language])]
    return {'title': named(request, row), 'facts': [fact for fact in facts if fact[1]], 'links': [link(request, 'edit-city', row['id'])],
        'note': '' if row['active'] else t(request, 'غير متاحة للاختيار حالياً.', 'Not available for selection.')}


def device(request, row):
    return {'title': t(request, 'هاتف أندرويد', 'Android phone'), 'links': [link(request, 'remove-device', row['id'], True)],
        'facts': [(t(request, 'أُضيف في', 'Added'), moment(request, row['created_at'])),
            (t(request, 'آخر اتصال', 'Last seen'), moment(request, row['updated_at']))]}


BUILDERS = {'events': event, 'services': service, 'mine': owned, 'reviews': reviewed, 'manage': reviewed,
    'registrations': registration, 'applications': application, 'requests': requested, 'reports': report,
    'feedback': note, 'users': account, 'audit': entry, 'announcements': announcement, 'categories': category,
    'locations': city, 'devices': device}


def week(request, hours):
    """Opening hours as (day, ranges) from Saturday to Friday, including closed days."""
    result = []
    for day in WEEK:
        ranges = [t(request, f"من {row['start']} إلى {row['end']}", f"{row['start']} to {row['end']}")
            for row in sorted(hours, key=lambda row: row['start']) if int(row['day']) == day]
        result.append((t(request, *DAYS[day]), t(request, '، ', ', ').join(ranges) or t(request, 'مغلق', 'Closed')))
    return result


def item_facts(request, row, names=None):
    """The facts of one event or service, in reading order. Unknown keys never reach the page."""
    payload, language = row['payload'], request.dashboard_language
    names = names or {}
    categories = t(request, '، ', ', ').join(filter(None, (named(request, value) for value in names.get('categories', []))))
    city_name = named(request, names['city']) if names.get('city') else ''
    country_name = named(request, names['country']) if names.get('country') else ''
    facts = []
    if row['kind'] == 'event':
        facts += [(t(request, 'المكان', 'Place'), place(request, payload)), ('speaker_name', payload.get('speaker_name')), ('topic', payload.get('topic'))]
    else:
        facts += [('type', choice(payload.get('type', ''), language)), ('address', payload.get('address')), ('price', price(request, payload))]
    facts += [(t(request, 'المدينة', 'City'), t(request, '، ', ', ').join(filter(None, [city_name, country_name]))), ('category_ids', categories),
        ('contact_person', payload.get('contact_person')), (t(request, 'الهاتف', 'Phone'), payload.get('phone')),
        ('registration_contact', payload.get('registration_contact'))]
    return [(label(key, language), value) for key, value in facts if value]


def occurrence_facts(request, row):
    zone, language = row['time_zone'], request.dashboard_language
    facts = [(label('seat_limit', language), row['seat_limit'])]
    if row['registration_deadline']:
        facts.append((t(request, 'آخر موعد للتسجيل', 'Register by'), dates.moment(row['registration_deadline'], zone, language)))
    if row['cancellation_cutoff_minutes']:
        limit = dates.parse(row['starts_at'])-timedelta(minutes=row['cancellation_cutoff_minutes'])
        facts.append((t(request, 'آخر موعد لإلغاء التسجيل', 'Cancel by'), dates.moment(limit, zone, language)))
    return facts


def subject(request, operation, target):
    """Name what a form or confirmation is about, reading only what this person may see.

    Returns (response, summary): a failed API response, or a dict with a name and optional date.
    """
    def read(path):
        response = call(request, '/api/v1/'+path)
        return (response, None) if response.status_code != 200 else (None, values(response))
    if operation in ('register', 'cancel-event', 'remove-reminder', 'reminder', 'reschedule'):
        failed, row = read(f'occurrences/{target}/')
        return failed, None if failed else {'name': title_of(row['payload']), 'when': when(request, row), 'row': row}
    if operation in ('series-register', 'duplicate', 'report'):
        record = Item.objects.filter(pk=target).only('kind').first()
        if not record:
            return None, None
        failed, row = read(f"{record.kind}s/{target}/")
        first = None if failed else main_date(row.get('occurrences') or [])
        return failed, None if failed else {'name': title_of(row['payload']), 'row': row,
            'when': when(request, first) if first and operation == 'duplicate' else None}
    if operation in ('claim', 'hide', 'unhide', 'delete-item', 'restore', 'unlock', 'decision'):
        failed, row = read(f'moderation/items/{target}/')
        return failed, None if failed else {'name': title_of(row['payload'])}
    if operation in ('cancel-registration', 'reconfirm'):
        row = next((value for value in values(call(request, '/api/v1/me/registrations/')) or [] if value['id'] == target), None)
        return None, {'name': row['title'], 'when': when(request, row['occurrence']), 'row': row} if row else None
    if operation == 'remove-registration':
        from catalog.exports import require_registrant_access
        from catalog.models import Registration
        from rest_framework.exceptions import PermissionDenied
        row = Registration.objects.select_related('user', 'occurrence__event').filter(pk=target).first()
        try:
            if row:
                require_registrant_access(request.dashboard_user, row.occurrence)
        except PermissionDenied:
            row = None
        return None, {'name': f'{row.user.name} · {row.user.email}', 'when': when(request, occurrence_data(row.occurrence)),
            'occurrence': row.occurrence_id} if row else None
    if operation in ('organizer-claim', 'organizer-unlock', 'organizer-decision'):
        row = OrganizerRequest.objects.filter(pk=target).first()
        return None, {'name': f'{row.name} · {row.workplace}'} if row else None
    if operation == 'resolve':
        row = next((value for value in values(call(request, '/api/v1/moderation/reports/')) or [] if value['id'] == target), None)
        return None, {'name': report(request, row)['title']} if row else None
    if operation in ('delete-user', 'roles', 'ban', 'follow-organizer', 'unfollow-organizer'):
        row = User.objects.filter(pk=target).first()
        private = operation in ('delete-user', 'roles', 'ban')
        if row and not private and not row.has_role('organizer'):
            return None, None
        return None, {'name': f'{row.name} · {row.email}' if private else row.name, 'row': row} if row else None
    if operation in ('follow-category', 'unfollow-category', 'edit-category'):
        row = Category.objects.filter(pk=target).first()
        return None, {'name': named(request, row)} if row else None
    if operation == 'edit-city':
        row = City.objects.filter(pk=target).first()
        return None, {'name': named(request, row)} if row else None
    return None, None


def followed_categories(request):
    if not allowed(request, 'user'):
        return set()
    return set((values(call(request, '/api/v1/me/follows/')) or {}).get('category_ids', []))
