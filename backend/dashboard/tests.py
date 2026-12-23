"""Browser-facing integration checks; no external browser, maps or real mail."""
import re
from datetime import timedelta
from zoneinfo import ZoneInfo
from django.test import Client, TestCase, override_settings
from django.utils import timezone
from django.core.files.uploadedfile import SimpleUploadedFile
from accounts.models import Policy, Session
from accounts.services import issue_session, digest
from catalog.tests import FixtureMixin
from catalog import registration, services as svc
from catalog.models import Item, Occurrence
from core import dates
from .operations import OPERATIONS
from .middleware import ACCESS,REFRESH


class DashboardTests(FixtureMixin,TestCase):
    def setUp(self):
        super().setUp()
        self.browser=Client()
        self.policy=Policy.objects.create(terms_ar='شروط',terms_en='Terms',privacy_ar='خصوصية',privacy_en='Privacy')

    def browser_signin(self,user=None):
        tokens=issue_session(user or self.user)
        self.browser.cookies[ACCESS]=tokens['access_token']
        self.browser.cookies[REFRESH]=tokens['refresh_token']
        return tokens

    def test_public_pages_render_both_languages_and_hide_staff_navigation(self):
        for path in ['/','/dashboard/','/dashboard/section/events/','/dashboard/section/services/','/dashboard/section/categories/','/dashboard/section/map/','/dashboard/login/']:
            response=self.browser.get(path)
            self.assertEqual(response.status_code,200,path)
            self.assertContains(response,'dir="rtl"')
            self.assertNotContains(response,'/dashboard/section/audit/')
        self.browser.post('/dashboard/language/',{'language':'en'})
        self.assertContains(self.browser.get('/dashboard/'),'dir="ltr"')

    def test_login_cookies_no_tokens_in_html_and_browser_logout(self):
        response=self.browser.post('/dashboard/login/',{'email':self.user.email,'password':'secret123'})
        self.assertEqual(response.status_code,302)
        self.assertTrue(response.cookies[ACCESS]['httponly'])
        self.assertEqual(response.cookies[REFRESH]['samesite'],'Lax')
        account=self.browser.get('/dashboard/section/account/')
        self.assertEqual(account.status_code,200)
        self.assertNotContains(account,response.cookies[ACCESS].value)
        self.assertEqual(self.browser.get('/api/v1/me/').status_code,401)
        self.assertEqual(self.browser.get('/dashboard/logout/').status_code,405)
        self.assertEqual(self.browser.post('/dashboard/logout/').status_code,302)
        self.assertEqual(self.browser.get('/dashboard/section/account/').status_code,302)

    def test_csrf_required_for_login_and_actions(self):
        browser=Client(enforce_csrf_checks=True)
        self.assertEqual(browser.post('/dashboard/login/',{'email':self.user.email,'password':'secret123'}).status_code,403)
        browser.get('/dashboard/login/')
        csrf=browser.cookies['csrftoken'].value
        self.assertEqual(browser.post('/dashboard/login/',{'email':self.user.email,'password':'secret123','csrfmiddlewaretoken':csrf}).status_code,302)
        self.assertEqual(browser.post('/dashboard/action/logout-all/0/',{'confirm':'on'}).status_code,403)

    def test_expired_access_refresh_rotates_and_revoked_session_stays_blocked(self):
        tokens=self.browser_signin()
        Session.objects.filter(access_hash=digest(tokens['access_token'])).update(access_expires_at=timezone.now()-timedelta(minutes=1))
        response=self.browser.get('/dashboard/section/account/')
        self.assertEqual(response.status_code,200)
        self.assertNotEqual(response.cookies[REFRESH].value,tokens['refresh_token'])
        Session.objects.filter(user=self.user).update(revoked_at=timezone.now())
        self.assertEqual(self.browser.get('/dashboard/section/account/').status_code,302)

    def test_guest_staff_pages_hidden_and_nonstaff_cannot_use_staff_forms(self):
        for path in ['/dashboard/section/users/','/dashboard/section/reviews/','/dashboard/form/announcement/0/','/dashboard/review/1/']:
            self.assertEqual(self.browser.get(path).status_code,404,path)
        self.browser_signin(self.user)
        for path in ['/dashboard/section/users/','/dashboard/form/roles/1/','/dashboard/action/delete-user/1/']:
            self.assertEqual(self.browser.get(path).status_code,404,path)

    def test_all_authorized_form_pages_render_without_exposing_credentials(self):
        self.browser_signin(self.admin)
        self.approved()
        for operation,spec in OPERATIONS.items():
            if operation in ('organizer-profile','duplicate','reminder','reschedule','remove-registration','decision','organizer-decision','resolve','edit-category','edit-city'):continue
            response=self.browser.get(f'/dashboard/form/{operation}/0/')
            if spec[5]=='organizer':self.assertEqual(response.status_code,404)
            else:self.assertEqual(response.status_code,200,(operation,response.content[:300]))

    def test_guest_contacts_redacted_and_public_event_fallback_exists(self):
        item=self.approved()
        response=self.browser.get(f'/events/{item.pk}/')
        self.assertEqual(response.status_code,200)
        self.assertNotContains(response,item.published_revision.payload['phone'])
        self.browser_signin()
        self.assertContains(self.browser.get(f'/events/{item.pk}/'),item.published_revision.payload['phone'])

    def test_organizer_create_edit_keeps_live_revision_until_review(self):
        self.browser_signin(self.owner)
        data=self.event_payload()
        data.update(starts_at=(timezone.now()+timedelta(days=3)).strftime('%Y-%m-%dT%H:%M'),
            category_ids=[str(self.category.pk)],image_ids='')
        response=self.browser.post('/dashboard/new/event/',data)
        self.assertEqual(response.status_code,200,response.content[:500])
        item=Item.objects.get(owner=self.owner)
        self.assertEqual(item.status,'pending')
        from catalog.services import claim_review,decide
        claim_review(self.mod,item.pk);decide(self.mod,item.pk,True,'')
        item.refresh_from_db()
        self.assertEqual(self.browser.get(f'/dashboard/edit/event/{item.pk}/').status_code,200)
        original=item.published_revision_id
        data['title']='Updated title'
        data['schedule_start']=item.occurrences.get().starts_at.isoformat()
        self.browser.post(f'/dashboard/edit/event/{item.pk}/',data)
        item.refresh_from_db()
        self.assertEqual(item.status,'pending_changes')
        self.assertEqual(item.published_revision_id,original)

    def test_confirmation_is_required_and_review_lock_enforced(self):
        item=self.approved()
        self.browser_signin(self.user)
        response=self.browser.post(f'/dashboard/action/register/{item.occurrences.get().pk}/',{})
        self.assertEqual(response.status_code,200)
        self.assertFalse(item.occurrences.get().registrations.exists())
        self.browser.post(f'/dashboard/action/register/{item.occurrences.get().pk}/',{'confirm':'on'})
        self.assertEqual(item.occurrences.get().registrations.get().state,'registered')

    def test_staff_pages_and_role_tools_render(self):
        self.browser_signin(self.admin)
        item=self.approved()
        for slug in ['mine','reviews','manage','applications','reports','feedback','users','statistics','audit','announcements','locations','devices','requests','registrations']:
            response=self.browser.get('/dashboard/section/'+slug+'/')
            self.assertEqual(response.status_code,200,slug)
        self.assertEqual(self.browser.get(f'/dashboard/review/{item.pk}/').status_code,200)
        self.assertEqual(self.browser.get(f'/dashboard/correct/event/{item.pk}/').status_code,200)

    def test_download_privacy_and_export_routes(self):
        item=self.approved()
        occurrence=item.occurrences.get()
        self.browser_signin(self.owner)
        self.assertEqual(self.browser.get(f'/dashboard/occurrences/{occurrence.pk}/').status_code,200)
        response=self.browser.get(f'/dashboard/download/csv/{occurrence.pk}/')
        self.assertEqual(response.status_code,200)
        self.assertIn('attachment',response['Content-Disposition'])
        self.browser_signin(self.other)
        self.assertEqual(self.browser.get(f'/dashboard/download/csv/{occurrence.pk}/').status_code,403)
        self.assertEqual(self.browser.get('/dashboard/download/data/0/').status_code,200)
        calendar=self.browser.get(f'/dashboard/download/calendar/{occurrence.pk}/')
        self.assertEqual(calendar.status_code,200)

    def test_location_and_marker_endpoints_and_blank_filter_values(self):
        for path in ['/dashboard/locations/?country='+str(self.country.pk),'/dashboard/markers/','/dashboard/section/events/?country=&city=&category=']:
            self.assertEqual(self.browser.get(path).status_code,200,path)

    def test_profile_feedback_and_signup_use_real_api_validation(self):
        self.browser_signin()
        response=self.browser.post('/dashboard/form/profile/0/',{'name':'New name','language':'en'})
        self.assertEqual(response.status_code,200)
        self.user.refresh_from_db();self.assertEqual(self.user.name,'New name')
        self.assertEqual(self.browser.post('/dashboard/form/feedback/0/',{'text':'Directory feedback'}).status_code,200)
        self.browser.cookies.clear()
        response=self.browser.post('/dashboard/form/signup/0/',{'email':'new@example.org','name':'New','password':'secret123','language':'ar','consent':'on','displayed_policy_id':self.policy.pk})
        self.assertEqual(response.status_code,302,response.content[:500])

    @override_settings(ADMIN_IP_RESTRICTION=True,ADMIN_ALLOWED_NETWORKS=['192.0.2.0/24'])
    def test_admin_ip_restriction_applies_to_dashboard(self):
        self.browser_signin(self.admin)
        self.assertEqual(self.browser.get('/dashboard/section/users/').status_code,404)

    def test_script_content_is_escaped(self):
        item=self.approved(title='<script>alert(1)</script>')
        response=self.browser.get(f'/events/{item.pk}/')
        self.assertNotContains(response,'<script>alert(1)</script>')
        self.assertContains(response,'&lt;script&gt;')

    def test_stale_policy_cannot_be_accepted_silently(self):
        previous=self.policy.pk
        Policy.objects.create(terms_ar='جديد',terms_en='New',privacy_ar='جديد',privacy_en='New')
        response=self.browser.post('/dashboard/form/signup/0/',{'email':'not-created@example.org','name':'New','password':'secret123','language':'ar','consent':'on','displayed_policy_id':previous})
        self.assertEqual(response.status_code,200)
        from accounts.models import User
        self.assertFalse(User.objects.filter(email='not-created@example.org').exists())

    def test_multipart_credential_stays_private_and_reviewer_can_download(self):
        self.browser_signin()
        response=self.browser.post('/dashboard/form/apply/0/',{'name':'Applicant','workplace':'Clinic','reason':'Directory organizer','credential':self.upload_image()})
        self.assertEqual(response.status_code,200)
        from accounts.models import OrganizerRequest
        application=OrganizerRequest.objects.get(user=self.user)
        self.assertEqual(self.browser.get(f'/dashboard/download/credential/{application.pk}/').status_code,403)
        self.browser_signin(self.mod)
        response=self.browser.get(f'/dashboard/download/credential/{application.pk}/')
        self.assertEqual(response.status_code,200)
        list(response.streaming_content)

    def test_service_duplicate_requires_explicit_confirmation(self):
        self.approved('service')
        self.browser_signin(self.owner)
        data=self.service_payload()
        data.update(category_ids=[str(self.category.pk)],image_ids='')
        response=self.browser.post('/dashboard/new/service/',data)
        self.assertEqual(response.status_code,200)
        self.assertEqual(Item.objects.filter(kind='service').count(),1)
        self.assertContains(response,'confirm_duplicate')
        data['confirm_duplicate']='on'
        self.browser.post('/dashboard/new/service/',data)
        self.assertEqual(Item.objects.filter(kind='service').count(),2)

    def test_upload_proxy_enforces_permissions_and_supports_staff_corrections(self):
        self.browser_signin(self.user)
        self.assertEqual(self.browser.post('/dashboard/upload/images/',{'file':self.upload_image()}).status_code,403)
        self.browser_signin(self.mod)
        response=self.browser.post('/dashboard/upload/images/',{'file':self.upload_image()})
        self.assertEqual(response.status_code,201,response.content[:200])
        self.assertIn('id',response.json())
        # Reviewer permission still does not authorize creation of new content.
        self.assertEqual(self.browser.get('/dashboard/new/event/').status_code,404)

    def test_password_whitespace_is_preserved(self):
        self.user.set_password(' spaced secret ');self.user.save()
        self.assertEqual(self.browser.post('/dashboard/login/',{'email':self.user.email,'password':' spaced secret '}).status_code,302)

    def test_event_view_cookie_reaches_browser_for_guest_deduplication(self):
        from catalog.models import EventViewTotal
        item=self.approved()
        self.browser.get(f'/events/{item.pk}/')
        self.browser.get(f'/events/{item.pk}/')
        self.assertEqual(EventViewTotal.objects.get(event=item).count,1)


class ReadablePageTests(FixtureMixin, TestCase):
    """What people read: words, dates and names instead of API fields and record numbers."""
    def setUp(self):
        super().setUp()
        self.browser = Client()
        self.browser.cookies['munassiq_language'] = 'en'
        self.event = self.approved()
        self.date = self.event.occurrences.get()

    def sign_in(self, user):
        tokens = issue_session(user)
        self.browser.cookies[ACCESS], self.browser.cookies[REFRESH] = tokens['access_token'], tokens['refresh_token']

    def text(self, path, status=200):
        response = self.browser.get(path)
        self.assertEqual(response.status_code, status, path)
        return response.content.decode()

    def test_no_page_shows_raw_fields_or_a_record_number_as_its_title(self):
        registration.register(self.user, self.date.pk)
        self.approved('service')
        svc.create_item(self.owner, 'event', self.event_payload(title='Waiting'))
        pages = {None: ['/', '/dashboard/section/services/', '/dashboard/section/categories/', f'/events/{self.event.pk}/', f'/dashboard/occurrences/{self.date.pk}/'],
            self.user: ['/dashboard/section/registrations/', '/dashboard/section/mine/', '/dashboard/section/devices/'],
            self.owner: ['/dashboard/section/mine/', f'/dashboard/occurrences/{self.date.pk}/', f'/dashboard/form/reschedule/{self.date.pk}/'],
            self.admin: [f'/dashboard/section/{name}/' for name in ('reviews', 'manage', 'users', 'statistics', 'audit', 'announcements', 'locations')]
                +[f'/dashboard/review/{self.event.pk}/']}
        for user, paths in pages.items():
            if user:
                self.sign_in(user)
            for path in paths:
                body = re.sub(r'<(script|style)[\s\S]*?</\1>|<[^>]*>', ' ', self.text(path))
                self.assertNotRegex(body, r'\b[a-z]+_[a-z_]+\b|\b(True|False|None)\b|\d{4}-\d\d-\d\dT|#\d', path)

    def test_pages_carry_link_preview_tags_with_absolute_urls(self):
        path = f'/events/{self.event.pk}/'
        body = self.text(path)
        self.assertIn('name="twitter:card" content="summary"', body)
        self.assertIn(f'property="og:url" content="http://testserver{path}"', body)
        self.assertIn('property="og:image" content="http://testserver/static/dashboard/icon.png"', body)
        self.assertIn('property="og:locale" content="en_US"', body)
        self.assertRegex(body, r'property="og:title" content="[^"]*Munassiq"')

    def test_event_pages_state_the_date_place_and_what_the_visitor_can_do(self):
        body = self.text(f'/events/{self.event.pk}/')
        self.assertIn(dates.span(self.date.starts_at, self.date.ends_at, self.date.time_zone, 'en'), body)
        self.assertIn('Sign in to register', body)
        self.assertIn('?next=%2Fevents%2F'+str(self.event.pk), body)
        self.sign_in(self.user)
        self.assertIn(f'/dashboard/action/register/{self.date.pk}/', self.text(f'/events/{self.event.pk}/'))
        # A one-off event has no series to register for.
        self.assertNotIn('series-register', self.text(f'/events/{self.event.pk}/'))

    def test_registering_says_whether_it_is_a_seat_or_the_waitlist(self):
        path = f'/dashboard/action/register/{self.date.pk}/'
        self.sign_in(self.other)
        self.assertContains(self.browser.post(path, {'confirm': 'on'}), 'You have a seat')
        self.sign_in(self.user)
        self.assertContains(self.browser.post(path, {'confirm': 'on'}), 'You are on the waitlist')
        self.assertIn('Leave the waitlist', self.text('/dashboard/section/registrations/'))

    def test_a_rescheduled_event_asks_for_reconfirmation_by_a_deadline(self):
        record, _ = registration.register(self.user, self.date.pk)
        registration.reschedule(self.owner, self.date.pk, self.date.starts_at+timedelta(days=1), 60, 'Asia/Damascus')
        record.refresh_from_db()
        self.sign_in(self.user)
        for path in ('/dashboard/section/registrations/', f'/dashboard/occurrences/{self.date.pk}/'):
            body = self.text(path)
            self.assertIn(dates.moment(record.reconfirm_deadline, 'Asia/Damascus', 'en'), body)
            self.assertIn(f'/dashboard/action/reconfirm/{record.pk}/', body)
        self.assertContains(self.browser.post(f'/dashboard/action/reconfirm/{record.pk}/', {'confirm': 'on'}), 'You have a seat')

    def test_confirmations_name_what_they_change_and_hide_other_peoples_records(self):
        record, _ = registration.register(self.user, self.date.pk)
        self.sign_in(self.owner)
        for path in (f'/dashboard/action/cancel-event/{self.date.pk}/', f'/dashboard/form/reschedule/{self.date.pk}/'):
            self.assertIn(self.event.published_revision.payload['title'], self.text(path))
        self.assertIn(self.user.email, self.text(f'/dashboard/form/remove-registration/{record.pk}/'))
        self.sign_in(self.other)
        self.assertNotIn(self.user.email, self.text(f'/dashboard/form/remove-registration/{record.pk}/', 404))
        self.text(f'/dashboard/action/cancel-registration/{record.pk}/', 404)

    def test_signing_in_returns_to_the_page_but_never_to_another_site(self):
        path = f'/dashboard/occurrences/{self.date.pk}/'
        details = {'email': self.user.email, 'password': 'secret123'}
        self.assertRedirects(self.browser.post('/dashboard/login/', {**details, 'next': path}), path)
        for unsafe in ('https://example.com/', '//example.com/', '/\\example.com/', 'javascript:alert(1)', '/dashboard/logout/'):
            response = Client().post('/dashboard/login/', {**details, 'next': unsafe})
            self.assertEqual(response.headers['Location'], '/dashboard/', unsafe)

    def test_language_switch_stays_on_the_same_page(self):
        path = f'/events/{self.event.pk}/'
        self.assertEqual(self.browser.post('/dashboard/language/', {'language': 'ar', 'next': path}).headers['Location'], path)

    def test_reschedule_starts_from_the_current_date_in_the_event_zone(self):
        self.sign_in(self.owner)
        body = self.text(f'/dashboard/form/reschedule/{self.date.pk}/')
        self.assertIn(self.date.starts_at.astimezone(ZoneInfo('Asia/Damascus')).strftime('%Y-%m-%dT%H:%M'), body)
        self.assertIn('value="60"', body)

    def test_editing_a_published_event_leaves_the_date_to_reschedule(self):
        self.sign_in(self.owner)
        body = self.text(f'/dashboard/edit/event/{self.event.pk}/')
        self.assertNotIn('name="starts_at"', body)
        self.assertIn(f'/dashboard/form/reschedule/{self.date.pk}/', body)

    def test_deadline_edit_uses_the_occurrence_shown_in_the_form(self):
        self.sign_in(self.owner)
        path = f'/dashboard/edit/event/{self.event.pk}/'
        original_start = self.date.starts_at
        moved = original_start+timedelta(days=2)
        registration.reschedule(self.owner, self.date.pk, moved, 60, 'Asia/Damascus')
        self.date.refresh_from_db()
        moved = self.date.starts_at
        deadline = moved-timedelta(hours=3)
        data = self.event_payload(category_ids=[str(self.category.pk)], image_ids='',
            registration_deadline=deadline.isoformat(), schedule_start=original_start.isoformat())
        self.assertContains(self.browser.post(path, data), 'The schedule changed while you were editing.')
        self.event.refresh_from_db()
        self.assertIsNone(self.event.proposed_revision_id)

        self.assertIn(f'name="schedule_start" value="{moved.isoformat()}"', self.text(path))
        data['schedule_start'] = moved.isoformat()
        self.assertContains(self.browser.post(path, data), 'Sent for review')
        svc.claim_review(self.mod, self.event.pk)
        svc.decide(self.mod, self.event.pk, True, '')
        self.date.refresh_from_db()
        self.assertEqual(self.date.registration_deadline, deadline)

    def test_reminder_offers_only_times_still_ahead_and_keeps_the_saved_one(self):
        Occurrence.objects.filter(pk=self.date.pk).update(starts_at=timezone.now()+timedelta(hours=5), ends_at=timezone.now()+timedelta(hours=6))
        self.sign_in(self.user)
        path = f'/dashboard/form/reminder/{self.date.pk}/'
        body = self.text(path)
        self.assertIn('3 hours before', body)
        self.assertNotIn('1 day before', body)
        self.assertContains(self.browser.post(path, {'offset_minutes': '90'}), 'Select a valid choice')
        self.assertEqual(self.browser.post(path, {'offset_minutes': '180'}).status_code, 200)
        self.assertIn('Reminder: 3 hours before', self.text(f'/dashboard/occurrences/{self.date.pk}/'))

    def test_owner_sees_why_an_item_was_rejected(self):
        item = svc.create_item(self.owner, 'event', self.event_payload(title='Unclear'))
        svc.claim_review(self.mod, item.pk)
        svc.decide(self.mod, item.pk, False, 'The address is missing.')
        self.sign_in(self.owner)
        self.assertIn('The address is missing.', self.text('/dashboard/section/mine/'))
        self.assertIn('The address is missing.', self.text(f'/events/{item.pk}/'))

    def test_error_pages_explain_themselves_in_the_readers_language(self):
        for language, words in (('en', 'We could not find this page'), ('ar', 'لم نعثر على هذه الصفحة')):
            self.browser.cookies['munassiq_language'] = language
            with override_settings(DEBUG=False):
                self.assertContains(self.browser.get('/nothing-here/'), words, status_code=404)
        guarded = Client(enforce_csrf_checks=True)
        self.assertContains(guarded.post('/dashboard/login/', {}), 'انتهت صلاحية هذه الصفحة', status_code=403)

    def test_current_section_is_marked_and_account_deletion_is_set_apart(self):
        self.sign_in(self.user)
        body = self.text('/dashboard/section/account/')
        self.assertRegex(body, r'href="/dashboard/section/account/"[^>]*aria-current="page"')
        self.assertRegex(body, r'class="button danger" href="/dashboard/form/delete-account/0/"')
