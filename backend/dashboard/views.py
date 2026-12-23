"""Dashboard routes. The page shell is in pages.py and each section's wording in cards.py."""
from urllib.parse import urlencode
from django import forms
from django.conf import settings
from django.http import Http404, JsonResponse
from django.shortcuts import redirect
from django.urls import reverse
from django.views.decorators.http import require_http_methods
from accounts.models import User
from accounts.services import audit
from catalog.models import Category, City, Item
from catalog.presentation import item_data, reference_names
from catalog.services import TIMING, editing_payload, next_date
from core import dates
from . import cards
from .bridge import call, values
from .forms import DashboardForm
from .labels import choice, label
from .middleware import clear_tokens, put_tokens
from .operations import BUTTONS, DANGEROUS, DONE, OPERATIONS, SUBMIT
from .pages import (allowed, api_error, errors, failure, go, guard, link, login_url, page, public_settings,
    reader_zone, refused, return_target, t)

# Arabic title, English title, API path, role.
SECTIONS = {
    'events': ('الفعاليات القادمة', 'Upcoming events', 'events/', 'public'),
    'services': ('نقاط الخدمة', 'Service points', 'services/', 'public'),
    'categories': ('التخصصات والمواضيع', 'Categories', 'categories/', 'public'),
    'mine': ('محتواي', 'My items', 'me/items/', 'user'),
    'registrations': ('تسجيلاتي', 'My registrations', 'me/registrations/', 'user'),
    'reviews': ('قائمة المراجعة', 'Review queue', 'moderation/items/', 'reviewer'),
    'applications': ('طلبات المنظّمين', 'Organizer applications', 'moderation/organizer-requests/', 'reviewer'),
    'reports': ('البلاغات', 'Reports', 'moderation/reports/', 'reviewer'),
    'feedback': ('الملاحظات', 'Feedback', 'moderation/feedback/', 'reviewer'),
    'users': ('إدارة الحسابات', 'Manage accounts', 'admin/users/', 'admin'),
    'statistics': ('الإحصاءات', 'Statistics', 'admin/statistics/', 'admin'),
    'audit': ('سجل التدقيق', 'Audit log', 'admin/audit/', 'admin'),
    'announcements': ('الإعلانات', 'Announcements', 'admin/announcements/', 'admin'),
    'locations': ('المدن والبلدات', 'Cities and towns', 'cities/', 'admin'),
    'devices': ('أجهزتي', 'My devices', 'me/devices/', 'user'),
    'requests': ('طلباتي للمنظّم', 'My organizer requests', 'me/organizer-requests/', 'user'),
    'policies': ('الشروط وسياسة الخصوصية', 'Terms and Privacy', 'policies/current/', 'public'),
}
FILTERS = ('country', 'city', 'category', 'currency', 'open_now', 'archive', 'starts_from', 'starts_until', 'status')
# Section to open after an operation. Others return to the date, item or account they were about.
AFTER = {'resolve': 'reports', 'organizer-decision': 'applications', 'organizer-claim': 'applications', 'organizer-unlock': 'applications',
    'category': 'categories', 'edit-category': 'categories', 'follow-category': 'categories', 'unfollow-category': 'categories',
    'city': 'locations', 'edit-city': 'locations', 'country': 'locations', 'currency': 'locations', 'roles': 'users', 'ban': 'users',
    'delete-user': 'users', 'announcement': 'announcements', 'policies': 'policies', 'remove-device': 'devices', 'duplicate': 'mine',
    'cancel-registration': 'registrations', 'reconfirm': 'registrations', 'series-register': 'registrations', 'apply': 'requests'}
DATE_OPERATIONS = ('register', 'reminder', 'remove-reminder', 'reschedule', 'cancel-event')
REVIEW_OPERATIONS = ('claim', 'hide', 'unhide', 'delete-item', 'restore', 'unlock', 'decision')


def follow_on(request, operation, target, about):
    """The page a finished form or action belongs to."""
    if operation in DATE_OPERATIONS:
        return go(request, 'العودة إلى موعد الفعالية', 'Back to this event date', 'occurrence', target, style='primary')
    if operation == 'remove-registration' and about:
        return go(request, 'العودة إلى المسجلين', 'Back to the registrants', 'occurrence', about['occurrence'], style='primary')
    if operation in REVIEW_OPERATIONS:
        return go(request, 'العودة إلى المراجعة', 'Back to the review', 'review', target, style='primary')
    if operation in ('follow-organizer', 'unfollow-organizer'):
        return go(request, 'صفحة المنظّم', 'Organizer page', 'organizer', target, style='primary')
    if operation == 'report' and about:
        return go(request, 'العودة إلى المحتوى', 'Back to the item', 'detail', about['row']['kind'], target, style='primary')
    slug = AFTER.get(operation, 'account')
    if slug == 'account' and not request.dashboard_user:
        return {'text': t(request, 'تسجيل الدخول', 'Sign in'), 'url': reverse('dashboard:login'), 'style': 'primary'}
    title = SECTIONS.get(slug, ('حسابي', 'My account'))
    return go(request, title[0], title[1], 'section', slug, style='primary')


@require_http_methods(['GET', 'POST'])
def login(request):
    from accounts.serializers import LoginSerializer
    target = return_target(request)
    form = DashboardForm(LoginSerializer, request.dashboard_language, request.POST if request.method == 'POST' else None)
    issues = []
    if request.method == 'POST' and form.is_valid():
        response = call(request, '/api/v1/auth/login/', 'POST', form.cleaned_data)
        if response.status_code == 200:
            result = redirect(target or 'dashboard:home')
            put_tokens(result, values(response))
            result.dashboard_tokens_handled = True
            return result
        issues = errors(request, response)
    signup, forgot = link(request, 'signup'), link(request, 'forgot')
    if target:
        signup['url'] += '?'+urlencode({'next': target})
    return page(request, 'dashboard/form.html', title=t(request, 'تسجيل الدخول', 'Sign in'), form=form, errors=issues,
        return_to=target, links=[signup, forgot], submit_label=t(request, 'تسجيل الدخول', 'Sign in'),
        notice=t(request, 'سجّل الدخول للمتابعة من حيث توقفت.', 'Sign in to continue where you left off.') if target else '')


@require_http_methods(['POST'])
def logout(request):
    if request.dashboard_user:
        call(request, '/api/v1/auth/logout/', 'POST')
    response = redirect('dashboard:login')
    clear_tokens(response)
    response.dashboard_tokens_handled = True
    return response


def keep_language(response, selected):
    response.set_cookie('munassiq_language', selected if selected in ('ar', 'en') else 'ar', max_age=31536000,
        secure=not settings.DEBUG, httponly=True, samesite='Lax')
    return response


@require_http_methods(['POST'])
def language(request):
    return keep_language(redirect(return_target(request, ('logout', 'language')) or 'dashboard:home'), request.POST.get('language', 'ar'))


def references(request, initial=None):
    initial = initial or {}
    result = {}
    for key, path in [('country_id', 'countries/'), ('category_ids', 'categories/'), ('currency_id', 'currencies/')]:
        result[key] = [(row['id'], cards.named(request, row)) for row in values(call(request, '/api/v1/'+path)) or []]
    country = request.POST.get('country_id') or initial.get('country_id') or request.GET.get('country')
    cities = values(call(request, '/api/v1/cities/?'+(urlencode({'country': country}) if country else ''))) or []
    selected = request.POST.get('city_id') or initial.get('city_id') or request.GET.get('city')
    if str(selected or '').isdigit() and not any(str(row['id']) == str(selected) for row in cities):
        city = City.objects.filter(pk=selected, active=True).first()
        if city:
            cities.append({'id': city.pk, 'name_ar': city.name_ar, 'name_en': city.name_en})
    result['city_id'] = [(row['id'], cards.named(request, row)) for row in cities]
    # Public venue picker loads all pages; the expected first-year list is small.
    venues, number = [], 1
    while number:
        data = values(call(request, f'/api/v1/services/?page={number}')) or {}
        venues += [(row['id'], row['payload'].get('name', '')) for row in data.get('results', [])]
        number = data.get('next_page')
    result['service_id'] = venues
    result['country'] = result['country_id']
    return result


def upload_fields(request, form, data):
    for field, path, destination in [('image_files', 'images', 'image_ids'), ('pdf_file', 'event-pdfs', 'pdf_id'), ('photo_file', 'images', 'photo_id')]:
        uploads = form.cleaned_data.get(field)
        if not uploads:
            continue
        for upload_file in uploads if isinstance(uploads, list) else [uploads]:
            response = call(request, f'/api/v1/uploads/{path}/', 'POST', files={'file': upload_file})
            if response.status_code != 201:
                raise forms.ValidationError(errors(request, response))
            asset = values(response)['id']
            if destination == 'image_ids':
                data.setdefault(destination, []).append(asset)
            else:
                data[destination] = asset


def reminder_choices(request, starts_at, current):
    """Offer only reminders that have not already passed, plus any custom one saved earlier."""
    from django.utils import timezone
    left = (dates.parse(starts_at)-timezone.now()).total_seconds()/60
    offsets = sorted({15, 60, 180, 1440, 2880, 10080} | ({current} if current else set()))
    return [(offset, cards.offset_text(request, offset)) for offset in offsets if offset < left]


def prepared(request, operation, target, about):
    """Starting values and options that depend on what the form is about."""
    row = (about or {}).get('row')
    if operation == 'reminder':
        current = (row.get('reminder') or {}).get('offset_minutes')
        return {'offset_minutes': current or 1440}, {'choices': {'offset_minutes': reminder_choices(request, row['starts_at'], current)}}
    if operation == 'reschedule':
        minutes = int((dates.parse(row['ends_at'])-dates.parse(row['starts_at'])).total_seconds())//60
        return {'starts_at': row['starts_at'], 'time_zone': row['time_zone'], 'duration_minutes': minutes}, {}
    if operation == 'duplicate':
        first = cards.main_date(row['occurrences'])
        return {'title': row['payload'].get('title', '')}, {'zone': first['time_zone'] if first else row['payload']['time_zone']}
    if operation == 'announcement':
        return {}, {'zone': reader_zone(request)}
    if operation == 'ban' and row:
        # The link says what will happen, so the box is already set to that.
        return {'banned': row.is_active, 'reason': row.ban_reason}, {}
    return {}, {}


@require_http_methods(['GET', 'POST'])
def operation_form(request, operation, target):
    if operation not in OPERATIONS:
        raise Http404
    ar, en, serializer, path, method, role, read_path = OPERATIONS[operation]
    denied = guard(request, role)
    if denied:
        return denied
    failed, about = cards.subject(request, operation, target)
    if failed is not None:
        return api_error(request, failed)
    if not about and operation in DATE_OPERATIONS+REVIEW_OPERATIONS+('duplicate', 'remove-registration', 'resolve', 'organizer-decision'):
        raise Http404
    initial, options = prepared(request, operation, target, about)
    if read_path and operation != 'reschedule':
        response = call(request, '/api/v1/'+read_path.format(id=target))
        if response.status_code != 200:
            return api_error(request, response)
        initial = values(response)
    if operation == 'organizer-profile':
        response = call(request, f'/api/v1/organizers/{request.dashboard_user.pk}/')
        if response.status_code == 200:
            initial = values(response)
    if operation == 'verify':
        initial = {'email': request.dashboard_user.email}
    policy = None
    if operation == 'signup':
        response = call(request, '/api/v1/policies/current/')
        if response.status_code != 200:
            return api_error(request, response)
        policy = values(response)
    fields = serializer().fields
    ref = references(request, initial) if any(name in fields for name in ('country_id', 'country', 'category_ids', 'service_id')) else {}
    form = DashboardForm(serializer, request.dashboard_language, request.POST if request.method == 'POST' else None,
        request.FILES if request.method == 'POST' else None, initial, ref, **options)
    issues = []
    if request.method == 'POST' and form.is_valid():
        try:
            data = form.api_data()
            if policy:
                if not data.get('consent'):
                    raise forms.ValidationError(t(request, 'الموافقة مطلوبة', 'Consent is required'))
                if request.POST.get('displayed_policy_id') != str(policy['id']):
                    raise forms.ValidationError(t(request, 'تغيرت الشروط. اقرأ النص الحالي ثم أعد الموافقة.', 'The policies changed. Read the current text and consent again.'))
                data['policy_id'] = policy['id']
            if operation == 'report':
                data['item_id'] = target
            upload_fields(request, form, data)
            files = {key: value for key, value in data.items() if hasattr(value, 'read')}
            data = {key: value for key, value in data.items() if key not in files}
            response = call(request, '/api/v1/'+path.format(id=target), method, data, files)
            if response.status_code < 300:
                return submitted(request, operation, target, about, data, response)
            issues = refused(request, form, response)
        except forms.ValidationError as exc:
            issues = exc.messages
    notices = {'reminder': t(request, 'تصل التذكيرات إلى تطبيق أندرويد فقط، لا إلى البريد الإلكتروني.', 'Reminders are delivered by the Android app only, not by email.'),
        'reschedule': t(request, 'سيُبلَّغ المسجلون، وقد يُطلب منهم تأكيد الحضور من جديد. من يُطلب منه ولا يؤكد في الوقت المحدد يفقد مقعده.', 'Registrants will be told and may be asked to reconfirm. Anyone asked who does not reconfirm in time loses their seat.')}
    title, submit = (ar, en), SUBMIT.get(operation, ('حفظ', 'Save'))
    if operation == 'ban' and about:
        title = submit = ('حظر الحساب', 'Ban account') if about['row'].is_active else ('إلغاء حظر الحساب', 'Unban account')
    return page(request, 'dashboard/form.html', title=t(request, *title), form=form, errors=issues, policy=policy, about=about,
        notice=notices.get(operation, ''), danger=operation in DANGEROUS and not (operation == 'ban' and about and not about['row'].is_active),
        return_to=return_target(request), submit_label=t(request, *submit))


def submitted(request, operation, target, about, data, response):
    if operation == 'signup':
        # Every page asks an unverified account to open the link in its inbox.
        result = redirect(return_target(request) or 'dashboard:home')
        put_tokens(result, values(response))
        result.dashboard_tokens_handled = True
        return result
    if operation in ('delete-account', 'password'):
        done = (('حُذف حسابك', 'Your account was deleted') if operation == 'delete-account'
            else ('تغيّرت كلمة المرور. سجّل الدخول بها.', 'Password changed. Sign in with the new one.'))
        request.dashboard_user = None
        result = page(request, title=t(request, *done), links=[go(request, 'تسجيل الدخول', 'Sign in', 'login', style='primary')])
        clear_tokens(result)
        result.dashboard_tokens_handled = True
        return result
    result = page(request, title=t(request, 'تم', 'Done') if operation in DONE else t(request, 'تم الحفظ', 'Saved'),
        notice=t(request, *DONE.get(operation, ('حُفظت التغييرات.', 'Your changes were saved.'))),
        links=[follow_on(request, operation, target, about)])
    if operation in ('profile', 'preferences') and data.get('language'):
        keep_language(result, data['language'])
    return result


def outcome(request, operation, data):
    """Say what changed, using the state the API returned."""
    states = {'registered': ('مقعدك محفوظ', 'You have a seat'), 'waitlisted': ('أنت في قائمة الانتظار', 'You are on the waitlist'),
        'pending_reconfirm': ('أكّد حضورك', 'Please reconfirm your place'), 'cancelled': ('أُلغي تسجيلك', 'Your registration was cancelled')}
    waiting = t(request, 'اكتملت المقاعد. سنخبرك إذا توفر لك مقعد.', 'The event is full. We will tell you if a seat opens.')
    rows = data if isinstance(data, list) else [data] if isinstance(data, dict) and 'state' in data else []
    if operation == 'series-register':
        seats, queue = (sum(row['state'] in group for row in rows) for group in (('registered', 'pending_reconfirm'), ('waitlisted',)))
        text = t(request, f'مواعيد لك فيها مقعد: {seats}. مواعيد في قائمة الانتظار: {queue}.', f'Dates with a seat: {seats}. Dates on the waitlist: {queue}.')
        return t(request, 'تم التسجيل في المواعيد القادمة', 'Registered for the upcoming dates'), text
    if operation in ('register', 'reconfirm', 'cancel-registration') and rows:
        state = rows[0]['state']
        return t(request, *states[state]), waiting if state == 'waitlisted' else ''
    done = {'claim': ('بدأت المراجعة', 'Review claimed', 'يمكنك الآن اتخاذ القرار.', 'You can decide now.'),
        'hide': ('أُخفي المحتوى', 'Item hidden', 'لم يعد ظاهراً للزوار.', 'Visitors can no longer see it.'),
        'unhide': ('ظهر المحتوى مجدداً', 'Item visible again', '', ''),
        'delete-item': ('حُذف المحتوى', 'Item deleted', 'يمكن استعادته خلال ثلاثة أيام.', 'It can be restored for three days.'),
        'restore': ('استُعيد المحتوى', 'Item restored', 'لم تُستعد التسجيلات السابقة.', 'Earlier registrations were not restored.'),
        'unlock': ('فُك قفل المراجعة', 'Review unlocked', '', ''), 'organizer-claim': ('بدأت مراجعة الطلب', 'Application claimed', '', ''),
        'organizer-unlock': ('فُك قفل الطلب', 'Application unlocked', '', ''),
        'cancel-event': ('أُلغيت الفعالية', 'Event cancelled', 'سيُبلَّغ المسجلون.', 'Registrants will be notified.'),
        'remove-reminder': ('أُزيل التذكير', 'Reminder removed', '', ''),
        'follow-organizer': ('تتابع هذا المنظّم الآن', 'You now follow this organizer', '', ''),
        'unfollow-organizer': ('أُلغيت المتابعة', 'Unfollowed', '', ''), 'follow-category': ('تتابع هذا التخصص الآن', 'You now follow this category', '', ''),
        'unfollow-category': ('أُلغيت المتابعة', 'Unfollowed', '', ''), 'delete-user': ('حُذف الحساب', 'Account deleted', '', ''),
        'remove-device': ('أُزيل الجهاز', 'Device removed', '', ''),
        'logout-all': ('سُجّل الخروج من جميع الأجهزة', 'Signed out on all devices', '', '')}[operation]
    return t(request, done[0], done[1]), t(request, done[2], done[3])


@require_http_methods(['GET', 'POST'])
def action(request, operation, target):
    if operation not in BUTTONS:
        raise Http404
    ar, en, path, method, role = BUTTONS[operation]
    denied = guard(request, role)
    if denied:
        return denied
    failed, about = cards.subject(request, operation, target)
    if failed is not None:
        return api_error(request, failed)
    if not about and operation not in ('remove-device', 'logout-all'):
        raise Http404
    form = forms.Form(request.POST if request.method == 'POST' else None)
    form.fields['confirm'] = forms.BooleanField(label=t(request, 'أؤكد تنفيذ هذا الإجراء', 'I confirm this action'), required=True)
    if request.method == 'POST' and form.is_valid():
        response = call(request, '/api/v1/'+path.format(id=target), method)
        if response.status_code >= 300:
            return api_error(request, response)
        data = values(response)
        title, text = outcome(request, operation, data)
        if operation == 'logout-all':
            request.dashboard_user = None
        links = [follow_on(request, operation, target, about)]
        rows = data if isinstance(data, list) else [data]
        if operation == 'register' and data['state'] == 'pending_reconfirm':
            links.insert(0, link(request, 'reconfirm', data['id'], True, style='primary'))
        if operation in ('register', 'reconfirm'):
            date_id = data['occurrence_id']
            links += [go(request, 'إضافة إلى التقويم', 'Add to calendar', 'download', 'calendar', date_id), link(request, 'reminder', date_id)]
        overlap = any(isinstance(row, dict) and row.get('overlap_warning') for row in rows)
        result = page(request, title=title, notice=text, about=about, links=links,
            warning=t(request, 'تنبيه: يوجد تعارض زمني مع تسجيل آخر.', 'Warning: this overlaps another registration.') if overlap else '')
        if operation == 'logout-all':
            clear_tokens(result)
            result.dashboard_tokens_handled = True
        return result
    return page(request, 'dashboard/form.html', title=t(request, ar, en), form=form, about=about,
        danger=operation in DANGEROUS, submit_label=t(request, ar, en))


def day_names(request):
    return [(day, t(request, *cards.DAYS[day])) for day in cards.WEEK]


@require_http_methods(['GET', 'POST'])
def item_form(request, kind, item_id=0, staff=False):
    from catalog.serializers import EventSerializer, ServiceSerializer
    if kind not in ('event', 'service'):
        raise Http404
    denied = guard(request, 'reviewer' if staff else 'organizer')
    if denied:
        return denied
    initial, scheduled = {'time_zone': 'Asia/Damascus'}, None
    if item_id:
        if staff:
            response = call(request, f'/api/v1/moderation/items/{item_id}/')
            if response.status_code != 200:
                return api_error(request, response)
        item = Item.objects.filter(pk=item_id, kind=kind, **({} if staff else {'owner': request.dashboard_user})).select_related('proposed_revision', 'published_revision').first()
        if not item:
            raise Http404
        revision = (item.published_revision or item.proposed_revision) if staff else (item.proposed_revision or item.published_revision)
        initial = dict(editing_payload(item, revision.payload))
        if kind == 'event' and item.published_revision_id:
            # The API refuses a new schedule here; dates are changed by rescheduling.
            scheduled = next_date(item)
    serializer = EventSerializer if kind == 'event' else ServiceSerializer
    form = DashboardForm(serializer, request.dashboard_language, request.POST if request.method == 'POST' else None,
        request.FILES if request.method == 'POST' else None, initial, references(request, initial),
        omit=TIMING if scheduled else (), zone=initial.get('time_zone'))
    issues = []
    duplicate_warning = False
    if request.method == 'POST' and form.is_valid():
        try:
            data = form.api_data()
            if scheduled:
                start = request.POST.get('schedule_start')
                if start != scheduled.starts_at.isoformat():
                    raise forms.ValidationError(t(request,
                        'تغيّر الموعد أثناء التعديل. راجع آخر مهلة للتسجيل ثم احفظ مجدداً.',
                        'The schedule changed while you were editing. Check the registration deadline and save again.'))
                data['starts_at'] = start
            wrong_photos = t(request, 'تعذر قراءة قائمة الصور. أعد تحميل الصفحة ثم حاول مجدداً.', 'The photo list could not be read. Reload the page and try again.')
            try:
                if request.POST.get('attachments_present'):
                    data['image_ids'] = [int(value) for value in request.POST.getlist('keep_image_id')]
                if request.POST.getlist('new_image_id'):
                    data.setdefault('image_ids', []).extend(int(value) for value in request.POST.getlist('new_image_id'))
            except ValueError:
                raise forms.ValidationError(wrong_photos)
            if request.POST.get('remove_pdf'):
                data['pdf_id'] = None
            if kind == 'service':
                if not item_id:
                    duplicate = call(request, '/api/v1/services/duplicate-check/', 'POST', {'name': data['name']})
                    if duplicate.status_code != 200:
                        return api_error(request, duplicate)
                    if values(duplicate)['similar_name_exists'] and not request.POST.get('confirm_duplicate'):
                        duplicate_warning = True
                        raise forms.ValidationError(t(request, 'يوجد اسم مشابه. راجعه ثم أكد المتابعة إن كانت هذه نقطة مختلفة.', 'A similar name exists. Review it, then confirm if this is a different service.'))
                data['hours'] = submitted_hours(request)
            upload_fields(request, form, data)
            path = f'moderation/items/{item_id}/' if staff else f'{kind}s/'+(f'{item_id}/' if item_id else '')
            response = call(request, '/api/v1/'+path, 'PATCH' if item_id else 'POST', data)
            if response.status_code < 300:
                if staff:
                    return page(request, title=t(request, 'نُشر التصحيح', 'Correction published'), current='manage',
                        links=[go(request, 'العودة إلى المراجعة', 'Back to the review', 'review', item_id, style='primary')])
                return page(request, title=t(request, 'أُرسل للمراجعة', 'Sent for review'), current='mine',
                    notice=t(request, 'سيظهر للزوار بعد موافقة المشرفين. تابع حالته في «محتواي».', 'Visitors will see it once a moderator approves it. Follow its status under My items.'),
                    links=[go(request, 'محتواي', 'My items', 'section', 'mine', style='primary')])
            issues = refused(request, form, response)
        except forms.ValidationError as exc:
            issues = exc.messages
    hours = initial.get('hours', [])
    if request.method == 'POST':
        hours = [{'day': d, 'start': s, 'end': e} for d, s, e in zip(*(request.POST.getlist('hour_'+name) for name in ('day', 'start', 'end')))]
        if request.POST.get('attachments_present'):
            kept = request.POST.getlist('keep_image_id')
            initial['image_ids'] = [value for value in initial.get('image_ids', []) if str(value) in kept]
            form.data = form.data.copy()
            form.data['image_ids'] = ','.join(kept)
    hours = sorted(hours, key=lambda row: (cards.WEEK.index(int(row['day'])) if str(row['day']).isdigit() and int(row['day']) < 7 else 7, str(row['start'])))
    titles = {('event', False): ('فعالية جديدة', 'New event'), ('event', True): ('تعديل الفعالية', 'Edit event'),
        ('service', False): ('نقطة خدمة جديدة', 'New service point'), ('service', True): ('تعديل نقطة الخدمة', 'Edit service point')}
    change = None
    if scheduled:
        change = {'start': scheduled.starts_at.isoformat(),
            'text': dates.span(scheduled.starts_at, scheduled.ends_at, scheduled.time_zone, request.dashboard_language),
            'link': None if staff and not allowed(request, 'reviewer') else link(request, 'reschedule', scheduled.pk)}
    return page(request, 'dashboard/form.html', title=t(request, *titles[kind, bool(item_id)]), current='manage' if staff else 'mine',
        form=form, errors=issues, service_hours=kind == 'service', hours=hours, day_names=day_names(request), schedule=change,
        map_picker=True, staff_edit=staff, existing_images=initial.get('image_ids', []), existing_pdf=initial.get('pdf_id'),
        duplicate_warning=duplicate_warning, new_image_ids=request.POST.getlist('new_image_id'),
        submit_label=t(request, 'نشر التصحيح', 'Publish correction') if staff else t(request, 'إرسال للمراجعة', 'Send for review'))


def submitted_hours(request):
    columns = [request.POST.getlist('hour_'+name) for name in ('day', 'start', 'end')]
    if len({len(column) for column in columns}) != 1:
        raise forms.ValidationError(t(request, 'ساعات العمل غير مكتملة. راجعها ثم حاول مجدداً.', 'The working hours are incomplete. Check them and try again.'))
    return [{'day': day, 'start': start, 'end': end} for day, start, end in zip(*columns) if start or end]


def home(request):
    return section(request, 'events')


def account(request):
    denied = guard(request, 'user')
    if denied:
        return denied
    organizer = allowed(request, 'organizer')
    groups = [
        (('الحساب', 'Account'), [link(request, 'profile'), link(request, 'email'), link(request, 'password'),
            None if request.dashboard_user.verified_at else link(request, 'verify')]),
        (('الإشعارات والمتابعات', 'Notifications and follows'), [link(request, 'preferences', text=t(request, 'تفضيلات الإشعارات', 'Notification preferences')),
            go(request, 'متابعاتي', 'My follows', 'section', 'follows'), go(request, 'أجهزتي', 'My devices', 'section', 'devices')]),
        (('المنظّم', 'Organizer'), [link(request, 'organizer-profile'), go(request, 'محتواي', 'My items', 'section', 'mine')] if organizer
            else [link(request, 'apply'), go(request, 'طلبات صفة المنظّم', 'My applications', 'section', 'requests')]),
        (('إعدادات التطبيق العامة', 'App administration'), [link(request, 'policies'), link(request, 'app-settings')]),
        (('المساعدة والخصوصية', 'Help and privacy'), [link(request, 'feedback'), go(request, 'تنزيل بياناتي', 'Download my data', 'download', 'data', 0),
            go(request, 'الشروط والخصوصية', 'Terms and Privacy', 'section', 'policies')]),
        (('الخروج والحذف', 'Signing out and deletion'), [link(request, 'logout-all', button=True, style=''), link(request, 'delete-account')]),
    ]
    return page(request, title=t(request, 'حسابي', 'My account'), current='account',
        groups=[{'title': t(request, *title), 'links': [entry for entry in links if entry]} for title, links in groups if any(links)])


def follows(request):
    denied = guard(request, 'user')
    if denied:
        return denied
    response = call(request, '/api/v1/me/follows/')
    if response.status_code != 200:
        return api_error(request, response)
    followed, rows = values(response), []
    for row in User.objects.filter(pk__in=followed['organizer_ids']):
        rows.append({'title': row.name, 'url': reverse('dashboard:organizer', args=[row.pk]), 'badge': t(request, 'منظّم', 'Organizer'),
            'links': [link(request, 'unfollow-organizer', row.pk, True)]})
    for row in Category.objects.filter(pk__in=followed['category_ids']):
        rows.append({'title': cards.named(request, row), 'badge': t(request, 'تخصص', 'Category'), 'links': [link(request, 'unfollow-category', row.pk, True)],
            'url': reverse('dashboard:section', args=['events'])+f'?category={row.pk}'})
    return page(request, title=t(request, 'متابعاتي', 'My follows'), current='account', cards=rows,
        empty=t(request, 'لا تتابع أحداً بعد. تابع منظّماً من صفحته، أو تخصصاً من قائمة التخصصات.', 'You are not following anyone yet. Follow an organizer from their page, or a topic from Categories.'))


def managed(request):
    """Every item in any state, for moderators; there is no API list for this."""
    audit(request.dashboard_user, 'item.dashboard_manage_read')
    rows = Item.objects.select_related('proposed_revision', 'published_revision', 'reviewer').order_by('-pk')
    if request.GET.get('status') in dict(Item.STATUSES):
        rows = rows.filter(status=request.GET['status'])
    if request.GET.get('q'):
        from catalog.search import normalize
        for word in normalize(request.GET['q']).split():
            rows = rows.filter(normalized_name__contains=word)
    try:
        number = max(1, int(request.GET.get('page', 1)))
    except ValueError:
        number = 1
    items = [item_data(row, request.dashboard_user, private=True, include_archive=True) for row in rows[(number-1)*30:number*30+1]]
    return {'results': items[:30], 'next_page': number+1 if len(items) > 30 else None}


@require_http_methods(['GET'])
def section(request, slug):
    if slug == 'account':
        return account(request)
    if slug == 'follows':
        return follows(request)
    if slug == 'map':
        return page(request, title=t(request, 'خريطة نقاط الخدمة', 'Service map'), current='map', map_view=True)
    response = None
    if slug == 'manage':
        denied = guard(request, 'reviewer')
        if denied:
            return denied
        title, data = t(request, 'إدارة جميع المحتويات', 'Manage all content'), managed(request)
    else:
        if slug not in SECTIONS:
            raise Http404
        ar, en, path, role = SECTIONS[slug]
        denied = guard(request, role)
        if denied:
            return denied
        title, query = t(request, ar, en), request.GET.copy()
        for key in list(query):
            if not query[key]:
                del query[key]
        if slug == 'events' and 'sort' not in query:
            query['sort'] = 'date'
        response = call(request, '/api/v1/'+path+'?'+query.urlencode())
        if response.status_code != 200 and slug in ('events', 'services'):
            # Keep the filters on the page so one wrong choice can be corrected.
            return page(request, title=title, current=slug, section=slug, errors=errors(request, response), status=response.status_code,
                filter_list=True, filters=references(request), filtering=True)
        if response.status_code != 200:
            return api_error(request, response)
        data = values(response)
    if slug == 'statistics':
        return page(request, title=title, current=slug, tiles=[(label(key, request.dashboard_language), value) for key, value in data.items()])
    if slug == 'policies':
        language = request.dashboard_language
        return page(request, title=title, prose=[(t(request, 'الشروط', 'Terms'), data['terms_'+language]), (t(request, 'الخصوصية', 'Privacy'), data['privacy_'+language])])
    rows = data.get('results', []) if isinstance(data, dict) else data
    request.followed_categories = cards.followed_categories(request) if slug == 'categories' else set()
    built = [cards.BUILDERS[slug](request, row) for row in rows or []]
    top = []
    if slug == 'mine' and allowed(request, 'organizer'):
        top = [go(request, 'فعالية جديدة', 'New event', 'item-create', 'event', style='primary'), go(request, 'نقطة خدمة جديدة', 'New service point', 'item-create', 'service', style='primary')]
    if slug == 'mine' and not allowed(request, 'organizer'):
        top = [link(request, 'apply')]
    for name, operations in [('categories', ['category']), ('locations', ['country', 'city', 'currency']), ('announcements', ['announcement'])]:
        if slug == name:
            top += [link(request, operation, style='primary') for operation in operations]
    parameter, following = 'page', data.get('next_page') if isinstance(data, dict) else None
    if slug == 'locations' and response.get('X-Next-Page'):
        following = response['X-Next-Page']
    for key, name in [('next_after', 'after'), ('next_before', 'before')]:
        if isinstance(data, dict) and data.get(key):
            parameter, following = name, data[key]
    next_url = None
    if following:
        query = request.GET.copy()
        query[parameter] = following
        next_url = '?'+query.urlencode()
    public = public_settings()
    empty = {'events': ('لا توجد فعاليات قادمة تطابق بحثك.', 'No upcoming events match your search.'), 'services': ('لا توجد نقاط خدمة تطابق بحثك.', 'No service points match your search.'),
        'registrations': ('لم تسجّل في أي فعالية بعد.', 'You have not registered for any events yet.'), 'mine': ('لم تضف أي محتوى بعد.', 'You have not added anything yet.'),
        'reviews': ('لا يوجد ما يحتاج إلى مراجعة.', 'Nothing is waiting for review.'), 'reports': ('لا توجد بلاغات مفتوحة.', 'There are no open reports.')}
    return page(request, title=title, current='account' if slug in ('devices', 'requests') else slug, cards=built, links=top, next_url=next_url,
        banners=values(call(request, '/api/v1/announcements/')) if slug == 'events' else [],
        organizer_guide=slug == 'mine', guide=getattr(public, 'guide_'+request.dashboard_language).strip(),
        filter_list=slug in ('events', 'services', 'locations', 'manage'), filtering=any(request.GET.get(name) for name in FILTERS),
        filters=references(request) if slug in ('events', 'services', 'locations') else {}, section=slug,
        empty=t(request, *empty.get(slug, ('لا توجد نتائج بعد.', 'Nothing here yet.'))))


def may_join(request, row):
    """The one next step towards a seat, for whoever is looking."""
    if not row['registration_open']:
        return None
    if not request.dashboard_user:
        here = reverse('dashboard:occurrence', args=[row['id']])
        return {'text': t(request, 'سجّل الدخول للتسجيل في الفعالية', 'Sign in to register'), 'style': 'primary',
            'url': reverse('dashboard:login')+'?'+urlencode({'next': here})}
    if not request.dashboard_user.verified_at:
        return link(request, 'verify', text=t(request, 'أكّد بريدك للتسجيل في الفعالية', 'Verify your email to register'), style='primary')
    return link(request, 'register', row['id'], True, style='primary')


def date_card(request, row):
    """One event date: when, whether it is open, and this person's place in it."""
    from django.utils import timezone
    record = row.get('registration')
    card = {'when': cards.when(request, row), 'facts': cards.occurrence_facts(request, row), 'links': []}
    started = dates.parse(row['starts_at']) <= timezone.now()
    if row['cancelled'] or row['archived']:
        card.update(cards.badge(request, 'cancelled' if row['cancelled'] else 'archived'))
    elif started:
        ended = dates.parse(row['ends_at']) <= timezone.now()
        card['badge'] = t(request, 'انتهت', 'Finished') if ended else t(request, 'بدأت', 'In progress')
    elif record and record['state'] != 'cancelled':
        card.update(cards.registration_state(request, record, row))
    elif row['registration_open']:
        card['links'] = [may_join(request, row)]
        if record:
            card['note'] = t(request, 'ألغي تسجيلك سابقاً. يمكنك التسجيل مجدداً.', 'Your registration was cancelled. You can register again.')
    else:
        card.update(cards.badge(request, 'closed'))
    return card


@require_http_methods(['GET'])
def detail(request, kind, item_id):
    if kind not in ('event', 'service'):
        raise Http404
    response = call(request, f'/api/v1/{kind}s/{item_id}/?'+request.GET.urlencode())
    if response.status_code != 200:
        return api_error(request, response)
    row = values(response)
    if kind == 'event':
        call(request, f'/api/v1/events/{item_id}/views/', 'POST')
    owner = allowed(request, 'organizer') and row['owner_id'] == request.dashboard_user.pk
    links = []
    if row.get('owner_id') and User.objects.filter(pk=row['owner_id'], is_active=True, role_grants__role='organizer').exists():
        links.append(go(request, 'المنظّم', 'Organizer', 'organizer', row['owner_id']))
    if owner:
        links += [go(request, 'تعديل', 'Edit', 'item-edit', kind, item_id), link(request, 'duplicate', item_id) if kind == 'event' else None]
    if allowed(request, 'reviewer'):
        links.append(go(request, 'صفحة المراجعة', 'Review page', 'review', item_id))
    links.append(link(request, 'report', item_id))
    rows, linked = row.get('occurrences') or [], []
    if kind == 'service':
        response = call(request, f'/api/v1/services/{item_id}/events/')
        linked = [cards.event(request, value) for value in (values(response) or {}).get('results', [])] if response.status_code == 200 else []
    built = []
    for value in rows:
        built.append({**date_card(request, value), 'url': reverse('dashboard:occurrence', args=[value['id']])})
    joinable = [value for value in rows if value['registration_open'] and (value.get('registration') or {}).get('state', 'cancelled') == 'cancelled']
    series = None
    if len(joinable) > 1 and request.dashboard_user and request.dashboard_user.verified_at:
        count = len(joinable)
        series = link(request, 'series-register', item_id, True, t(request, f'التسجيل في جميع المواعيد القادمة ({count})', f'Register for all upcoming dates ({count})'), 'primary')
    return page(request, 'dashboard/detail.html', title=cards.title_of(row['payload']), current=kind+'s', item=row, links=links,
        fields=cards.item_facts(request, row, row.get('names')), week=cards.week(request, row['payload'].get('hours', [])) if kind == 'service' and row['payload'].get('hours') else [],
        open_now=row.get('open_now'), dates=built, series=series, linked=linked, state=owned_state(request, row))


def owned_state(request, row):
    """An unpublished or criticised item, explained to its owner."""
    if 'warning' not in row and row['status'] == 'approved':
        return None
    card = cards.owned(request, row) if row['status'] != 'approved' else {'note': cards.owned(request, row)['note']}
    return card if card.get('note') or row['status'] != 'approved' else None


@require_http_methods(['GET'])
def review(request, item_id):
    denied = guard(request, 'reviewer')
    if denied:
        return denied
    response = call(request, f'/api/v1/moderation/items/{item_id}/')
    if response.status_code != 200:
        return api_error(request, response)
    row = values(response)
    state, record = row['status'], Item.objects.only('locked', 'reviewer_id').get(pk=item_id)
    pending, mine = state in ('pending', 'pending_changes'), record.locked and record.reviewer_id == request.dashboard_user.pk
    links = [link(request, 'decision', item_id, style='primary') if pending and mine else None,
        link(request, 'claim', item_id, True, style='primary') if pending and not record.locked else None,
        go(request, 'تصحيح فوري بواسطة المشرف', 'Immediate staff correction', 'staff-edit', row['kind'], item_id) if state != 'soft_deleted' else None,
        link(request, 'unlock', item_id, True) if record.locked and not mine else None,
        link(request, 'unhide', item_id, True) if state == 'hidden' else None,
        link(request, 'restore', item_id, True) if state == 'soft_deleted' else None,
        link(request, 'hide', item_id, True) if state not in ('hidden', 'soft_deleted') else None,
        link(request, 'delete-item', item_id, True) if state != 'soft_deleted' else None]
    card = cards.reviewed(request, row)
    if record.locked and not mine:
        card['note'] = t(request, 'يراجعه حالياً: ', 'Being reviewed by: ')+str(row['reviewer_name'])
    names = row.get('names') or reference_names(row['payload'])
    payload = row['payload']
    built = [{**date_card(request, value), 'links': [], 'url': reverse('dashboard:occurrence', args=[value['id']])} for value in row.get('occurrences') or []]
    if row['kind'] == 'event' and not built:
        built = [{'when': cards.when(request, cards.proposed_date(payload)),
            'facts': [(label('seat_limit', request.dashboard_language), payload['seat_limit'])]
                +([(label('recurrence', request.dashboard_language), f"{choice(payload['recurrence'], request.dashboard_language)} × {payload['occurrence_count']}")] if payload['recurrence'] != 'none' else [])}]
    return page(request, 'dashboard/detail.html', title=cards.title_of(payload), current='reviews' if pending else 'manage', item=row, links=links,
        fields=cards.item_facts(request, row, names), week=cards.week(request, payload['hours']) if payload.get('hours') else [], dates=built, state=card, reviewing=True)


@require_http_methods(['GET'])
def occurrence(request, occurrence_id):
    response = call(request, f'/api/v1/occurrences/{occurrence_id}/?'+request.GET.urlencode())
    if response.status_code != 200:
        return api_error(request, response)
    row = values(response)
    from django.utils import timezone
    ahead = not row['archived'] and not row['cancelled'] and dates.parse(row['starts_at']) > timezone.now()
    kind = {'kind': 'event', 'payload': row['payload']}
    links = [go(request, 'صفحة الفعالية', 'Event page', 'detail', 'event', row['event_id'])]
    if ahead:
        links.append(go(request, 'إضافة إلى التقويم', 'Add to calendar', 'download', 'calendar', occurrence_id))
        if row['reminder']:
            offset = cards.offset_text(request, row['reminder']['offset_minutes'])
            links += [link(request, 'reminder', occurrence_id, text=t(request, 'التذكير: ', 'Reminder: ')+offset), link(request, 'remove-reminder', occurrence_id, True)]
        else:
            links.append(link(request, 'reminder', occurrence_id))
    manage, exports, tiles, people = [], [], [], []
    roster = None
    if request.dashboard_user:
        # Roster access is enforced by the existing export API, including staff
        # stewardship restrictions. Never infer permission from a hidden button.
        roster = call(request, f'/api/v1/organizer/occurrences/{occurrence_id}/registrants/')
        if roster.status_code == 200:
            exports = [go(request, *text, 'download', name, occurrence_id) for name, text in EXPORTS.items()]
            people = [{'title': person['name'], **cards.badge(request, person['state']), 'text': person['email'],
                'links': [link(request, 'remove-registration', person['id'], text=t(request, 'إزالة التسجيل', 'Remove registration'))]} for person in values(roster)]
            stats = call(request, f'/api/v1/organizer/occurrences/{occurrence_id}/stats/')
            if stats.status_code == 200:
                tiles = [(label(key, request.dashboard_language), value) for key, value in values(stats).items()]
        if ahead and (roster.status_code == 200 or allowed(request, 'reviewer')):
            manage = [link(request, 'reschedule', occurrence_id), link(request, 'cancel-event', occurrence_id, True)]
    return page(request, 'dashboard/occurrence.html', title=cards.title_of(row['payload']), current='events', payload=row['payload'],
        date=date_card(request, row), fields=cards.item_facts(request, kind, row['names']), links=links, manage=manage, exports=exports,
        tiles=tiles, people=people, roster=bool(roster is not None and roster.status_code == 200))


EXPORTS = {'csv': ('المسجلون (CSV)', 'Registrants (CSV)'), 'pdf': ('المسجلون (PDF)', 'Registrants (PDF)'),
    'waitlist-csv': ('قائمة الانتظار (CSV)', 'Waitlist (CSV)'), 'waitlist-pdf': ('قائمة الانتظار (PDF)', 'Waitlist (PDF)')}


@require_http_methods(['GET'])
def organizer(request, organizer_id):
    response = call(request, f'/api/v1/organizers/{organizer_id}/')
    if response.status_code != 200:
        return api_error(request, response)
    profile = values(response)
    events = values(call(request, f'/api/v1/organizers/{organizer_id}/events/')) or {}
    followed = organizer_id in ((values(call(request, '/api/v1/me/follows/')) or {}).get('organizer_ids', []) if request.dashboard_user else [])
    if request.dashboard_user:
        follow = link(request, 'unfollow-organizer' if followed else 'follow-organizer', organizer_id, True, style='' if followed else 'primary')
    else:
        follow = {'text': t(request, 'سجّل الدخول لمتابعة المنظّم', 'Sign in to follow'), 'url': login_url(request), 'style': ''}
    return page(request, title=profile['name'], notice=profile['bio'], verified=profile['verified'], photo_id=profile['photo_id'], links=[follow],
        cards=[cards.event(request, row) for row in events.get('results', [])], empty=t(request, 'لا توجد فعاليات قادمة لهذا المنظّم.', 'This organizer has no upcoming events.'))


@require_http_methods(['GET'])
def download(request, kind, target):
    paths = {'data': 'me/data-export/', 'credential': f'moderation/organizer-requests/{target}/credential/',
        'file': f'files/{target}/', 'calendar': f'occurrences/{target}/calendar.ics'}
    if kind in EXPORTS:
        paths[kind] = f'organizer/occurrences/{target}/registrants/export/?format={kind.split("-")[-1]}'+('&state=waitlisted' if kind.startswith('waitlist') else '')
    if kind not in paths:
        raise Http404
    response = call(request, '/api/v1/'+paths[kind])
    if response.status_code >= 300:
        return api_error(request, response)
    if hasattr(response, 'accepted_renderer'):
        response.render()
    return response


@require_http_methods(['GET'])
def location_data(request):
    response = call(request, '/api/v1/cities/?'+request.GET.urlencode())
    result = JsonResponse(values(response), safe=False, status=response.status_code)
    for name in ('X-Next-Page', 'X-Location-Attribution'):
        if response.get(name):
            result[name] = response[name]
    return result


@require_http_methods(['GET'])
def markers(request):
    response = call(request, '/api/v1/map/services/?'+request.GET.urlencode())
    return JsonResponse(values(response), status=response.status_code)


@require_http_methods(['POST'])
def upload(request, kind):
    if kind not in ('images', 'event-pdfs'):
        raise Http404
    denied = guard(request, 'user')
    if denied:
        return denied
    file = request.FILES.get('file')
    if not file:
        return JsonResponse({'detail': t(request, 'اختر ملفاً', 'Choose a file')}, status=400)
    response = call(request, f'/api/v1/uploads/{kind}/', 'POST', files={'file': file})
    data = values(response)
    return JsonResponse(data if response.status_code < 300 else {'detail': ' '.join(errors(request, response))}, status=response.status_code)


def not_found(request, exception=None):
    if request.path.startswith('/api/'):
        return JsonResponse({'detail': 'Not found.'}, status=404)
    return failure(request, 404, 'لم نعثر على هذه الصفحة', 'We could not find this page',
        'قد يكون الرابط قديماً أو كُتب بشكل غير صحيح، أو أنك تحتاج إلى تسجيل الدخول لعرضها.', 'The link may be old or mistyped, or you may need to sign in to see it.')


def server_error(request):
    if request.path.startswith('/api/'):
        return JsonResponse({'detail': 'Server error.'}, status=500)
    return failure(request, 500, 'حدث خطأ لدينا', 'Something went wrong on our side',
        'لم يكتمل طلبك. حاول مجدداً بعد قليل.', 'Your request was not completed. Please try again shortly.')


def csrf_failure(request, reason=''):
    return failure(request, 403, 'انتهت صلاحية هذه الصفحة', 'This page has expired',
        'لم يُحفظ شيء. عُد إلى الصفحة السابقة وأعد تحميلها ثم حاول مجدداً. إن تكرر ذلك، فاسمح بملفات تعريف الارتباط لهذا الموقع.',
        'Nothing was saved. Go back, reload the page and try again. If this keeps happening, allow cookies for this site.')
