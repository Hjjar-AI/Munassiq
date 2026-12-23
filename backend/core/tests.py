"""Core tests do not create a database."""
import ast
import os
import re
from pathlib import Path
from unittest.mock import patch
from django.core.exceptions import ImproperlyConfigured
from django.test import SimpleTestCase
from django.utils import translation
from rest_framework.exceptions import Throttled, ValidationError
from config.environment import boolean, csv
from . import dates
from .messages import exception_handler, translated


class ConfigurationTests(SimpleTestCase):
    def test_invalid_boolean_is_rejected(self):
        with patch.dict(os.environ, {"CHECK_BOOLEAN": "maybe"}):
            with self.assertRaises(ImproperlyConfigured):
                boolean("CHECK_BOOLEAN")

    def test_explicit_false(self):
        with patch.dict(os.environ, {"CHECK_BOOLEAN": "false"}):
            self.assertFalse(boolean("CHECK_BOOLEAN", True))

    def test_list_discards_empty_entries(self):
        with patch.dict(os.environ, {"CHECK_LIST": "one, ,two"}):
            self.assertEqual(csv("CHECK_LIST"), ["one", "two"])


class CoreEndpointTests(SimpleTestCase):
    def test_health_is_public_and_database_independent(self):
        response = self.client.get("/api/v1/health/")
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.json(), {"status": "ok", "service": "munassiq"})

    def test_health_rejects_mutation(self):
        self.assertEqual(self.client.post("/api/v1/health/").status_code, 405)

    def test_schema_is_available(self):
        response = self.client.get("/api/v1/schema/?format=json")
        self.assertEqual(response.status_code, 200)
        self.assertIn("/api/v1/health/", response.json()["paths"])

    def test_documentation_page_is_available(self):
        self.assertEqual(self.client.get("/api/v1/docs/").status_code, 200)


class MessageTests(SimpleTestCase):
    def raised(self):
        """Every literal message passed to an API exception anywhere in the server code."""
        names = {'ValidationError', 'PermissionDenied', 'AuthenticationFailed', 'APIException', 'NotFound'}

        def strings(node):
            if isinstance(node, ast.Constant) and isinstance(node.value, str):
                return [node.value]
            if isinstance(node, ast.JoinedStr):
                return [''.join(part.value if isinstance(part, ast.Constant) else '8' for part in node.values)]
            if isinstance(node, ast.Dict):
                return [text for value in node.values for text in strings(value)]
            if isinstance(node, ast.IfExp):
                return strings(node.body)+strings(node.orelse)
            return []
        root = Path(__file__).resolve().parents[1]
        for path in root.rglob('*.py'):
            if 'migrations' in path.parts or path.name.startswith('test') or path.parent.name == 'dashboard':
                continue
            for node in ast.walk(ast.parse(path.read_text(encoding='utf-8'))):
                name = getattr(getattr(node, 'func', None), 'attr', getattr(getattr(node, 'func', None), 'id', ''))
                if isinstance(node, ast.Call) and name in names:
                    for argument in node.args:
                        yield from ((path.name, node.lineno, text) for text in strings(argument))

    def test_every_api_error_has_arabic_wording(self):
        rows = list(self.raised())
        self.assertGreater(len(rows), 100)
        missing = [row for row in rows if not re.search('[\u0600-\u06ff]', translated(row[2], 'ar'))]
        self.assertEqual(missing, [])

    def test_language_follows_the_request_and_unknown_text_is_kept(self):
        for language in ('ar', 'en'):
            with translation.override(language):
                response = exception_handler(ValidationError({'field': ['Registration is closed.', 'Not here']}), {})
            self.assertEqual(response.status_code, 400)
            self.assertEqual(str(response.data['field'][0]), 'أُغلق التسجيل في هذا الموعد.' if language == 'ar' else 'Registration is closed.')
            self.assertEqual(str(response.data['field'][1]), 'Not here')

    def test_missing_records_and_waiting_time_are_plain_words(self):
        with translation.override('en'):
            self.assertEqual(translated('No Occurrence matches the given query.'), 'This was not found or is no longer available.')
            self.assertEqual(str(exception_handler(Throttled(61), {}).data['detail']), 'Too many attempts. Try again in 2 minutes.')
        with translation.override('ar'):
            self.assertIn('دقيقتين', str(exception_handler(Throttled(61), {}).data['detail']))


class DateTests(SimpleTestCase):
    def test_ranges_use_the_event_zone_and_spell_out_the_end(self):
        start, end = '2026-12-24T22:30:00+00:00', '2026-12-25T00:00:00Z'
        self.assertEqual(dates.span(start, end, 'Asia/Damascus', 'ar'), 'الجمعة 25 ديسمبر 2026، من 1:30\u00a0ص إلى 3:00\u00a0ص')
        self.assertEqual(dates.span(start, end, 'Asia/Damascus', 'en'), 'Friday 25 December 2026, 1:30\u00a0AM to 3:00\u00a0AM')
        self.assertIn('إلى الجمعة', dates.span(start, end, 'UTC', 'ar'))
        self.assertTrue(dates.differs(start, 'Asia/Damascus', 'UTC'))
        self.assertFalse(dates.differs(start, 'Asia/Damascus', 'Asia/Riyadh'))
