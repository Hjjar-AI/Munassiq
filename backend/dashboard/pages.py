"""The page shell, permissions, links and error wording shared by every dashboard view."""
from types import SimpleNamespace
from urllib.parse import urlencode
from django.conf import settings
from django.http import Http404
from django.shortcuts import redirect, render
from django.urls import reverse
from django.utils.http import url_has_allowed_host_and_scheme
from accounts.permissions import Administrator
from notifications.models import AppSettings, Preferences
from .bridge import values
from .labels import label, word
from .operations import BUTTONS, DANGEROUS, OPERATIONS

# Role, section, Arabic, English.
NAVIGATION = [
    ('public', 'events', 'الفعاليات', 'Events'), ('public', 'services', 'نقاط الخدمة', 'Services'),
    ('public', 'map', 'الخريطة', 'Map'), ('public', 'categories', 'التخصصات', 'Categories'),
    ('user', 'mine', 'محتواي', 'My items'), ('user', 'registrations', 'تسجيلاتي', 'My registrations'),
    ('user', 'account', 'حسابي', 'My account'),
    ('reviewer', 'reviews', 'مراجعة المحتوى', 'Content review'), ('reviewer', 'manage', 'إدارة المحتوى', 'Manage content'),
    ('reviewer', 'applications', 'طلبات المنظّمين', 'Organizer requests'), ('reviewer', 'reports', 'البلاغات', 'Reports'),
    ('reviewer', 'feedback', 'الملاحظات', 'Feedback'),
    ('admin', 'users', 'الحسابات', 'Accounts'), ('admin', 'statistics', 'الإحصاءات', 'Statistics'),
    ('admin', 'audit', 'سجل التدقيق', 'Audit log'), ('admin', 'announcements', 'الإعلانات', 'Announcements'),
    ('admin', 'locations', 'الأماكن', 'Locations'),
]


def t(request, arabic, english):
    return word(request.dashboard_language, arabic, english)


def named(request, row):
    """The Arabic or English name of a model row or an API reference."""
    if isinstance(row, dict):
        return row.get('name_ar', row.get('ar')) if request.dashboard_language == 'ar' else row.get('name_en', row.get('en'))
    return row.name_ar if request.dashboard_language == 'ar' else row.name_en


def allowed(request, role):
    user = request.dashboard_user
    if role == 'public': return True
    if not user: return False
    if role == 'user': return True
    if role == 'admin':
        return Administrator().has_permission(SimpleNamespace(user=user, META=request.META), None)
    if role == 'reviewer':
        return user.has_role('moderator') or allowed(request, 'admin')
    return user.has_role(role)


def return_target(request, blocked=('login', 'logout', 'language')):
    """A page on this site to come back to, taken from the form or query. Never another site."""
    target = request.POST.get('next') or request.GET.get('next') or ''
    local = target.startswith('/') and url_has_allowed_host_and_scheme(target, allowed_hosts=None)
    return target if local and not target.startswith(tuple(reverse('dashboard:'+name) for name in blocked)) else ''


def login_url(request):
    here = request.get_full_path()
    home = reverse('dashboard:home')
    if here.startswith(reverse('dashboard:login')) or here in ('/', home):
        return reverse('dashboard:login')
    return reverse('dashboard:login')+'?'+urlencode({'next': here})


def guard(request, role):
    if allowed(request, role): return None
    if not request.dashboard_user and role in ('user', 'organizer'):
        return redirect(login_url(request))
    raise Http404


def reader_zone(request):
    """The zone this person chose for their own times."""
    if not request.dashboard_user:
        return 'Asia/Damascus'
    row = Preferences.objects.filter(user=request.dashboard_user).values_list('time_zone', flat=True).first()
    return row or 'Asia/Damascus'


def public_settings():
    return AppSettings.objects.filter(pk=1).first() or AppSettings()


def page(request, template='dashboard/page.html', status=200, current='', **context):
    public = public_settings()
    user = request.dashboard_user
    context.update(user=user, lang=request.dashboard_language, rtl=request.dashboard_language == 'ar',
        nav=[{'slug': slug, 'text': t(request, arabic, english), 'current': slug == current}
            for role, slug, arabic, english in NAVIGATION if allowed(request, role)],
        here=request.get_full_path(), login_url=login_url(request), unverified=bool(user and not user.verified_at),
        support_email=public.support_email, apk_url=public.apk_download_url, tile_url=settings.MAP_TILE_URL)
    return render(request, template, context, status=status)


def link(request, operation, target=0, button=False, text=None, style=None):
    spec = (BUTTONS if button else OPERATIONS)[operation]
    if not allowed(request, spec[4] if button else spec[5]): return None
    if style is None:
        style = 'danger' if operation in DANGEROUS else ''
    return {'text': text or t(request, spec[0], spec[1]), 'style': style,
        'url': reverse('dashboard:action' if button else 'dashboard:form', args=[operation, target])}


def go(request, arabic, english, name, *args, style='', query=''):
    return {'text': t(request, arabic, english), 'url': reverse('dashboard:'+name, args=args)+query, 'style': style}


def problems(data, field=''):
    """Flatten nested API errors into (field, message) pairs."""
    if isinstance(data, dict):
        return [row for name, value in data.items()
            for row in problems(value, field if name in ('detail', 'non_field_errors') else field or name)]
    if isinstance(data, (list, tuple)):
        return [row for value in data for row in problems(value, field)]
    return [(field, str(data))] if data else []


def errors(request, response):
    rows = [f'{label(field, request.dashboard_language)}: {text}' if field else text for field, text in problems(values(response))]
    return list(dict.fromkeys(rows)) or [t(request, 'حدث خطأ. حاول مجدداً.', 'Something went wrong. Try again.')]


def refused(request, form, response):
    """Mark the fields the API refused, and return the same messages for the summary."""
    for field, text in problems(values(response)):
        if field in form.fields and not form.fields[field].widget.is_hidden:
            form.add_error(field, text)
    return errors(request, response)


def api_error(request, response):
    missing = response.status_code == 404
    return page(request, title=t(request, 'هذه الصفحة غير متاحة', 'This page is not available') if missing
        else t(request, 'تعذر إتمام الطلب', 'Request could not be completed'), errors=errors(request, response),
        links=[go(request, 'الفعاليات القادمة', 'Upcoming events', 'home')], status=response.status_code)


def failure(request, status, arabic, english, arabic_help, english_help):
    """A page for errors outside the views. It reads no database, so it also works when that is down."""
    language = getattr(request, 'dashboard_language', 'ar')
    return render(request, 'dashboard/failure.html', {'lang': language, 'rtl': language == 'ar', 'code': status,
        'title': word(language, arabic, english), 'help': word(language, arabic_help, english_help)}, status=status)
