"""Arabic wording for the API's own English error messages.

Django and REST framework translate their built-in messages. This project's rules
raise plain English sentences, so this table supplies the Arabic when a request
asks for it. The English text stays the key: change both places together.
"""
import re
from math import ceil
from django.utils.translation import get_language
from rest_framework.exceptions import ErrorDetail, Throttled
from rest_framework.views import exception_handler as default_handler

ARABIC = {
    # Accounts and sessions
    'Invalid authorization header.': 'انتهت الجلسة. سجّل الدخول مجدداً.',
    'Invalid access token.': 'انتهت الجلسة. سجّل الدخول مجدداً.',
    'Session expired or revoked.': 'انتهت الجلسة. سجّل الدخول مجدداً.',
    'Invalid email or password.': 'البريد الإلكتروني أو كلمة المرور غير صحيحة.',
    'Incorrect password.': 'كلمة المرور غير صحيحة.',
    'Account banned.': 'هذا الحساب محظور.',
    'Expired or invalid link.': 'الرابط غير صالح أو انتهت صلاحيته. اطلب رابطاً جديداً.',
    'Email unavailable.': 'لا يمكن استخدام هذا البريد الإلكتروني.',
    'Unable to create this account. Try account recovery.':
        'تعذر إنشاء الحساب. إن كان لديك حساب، فاستخدم «نسيت كلمة المرور».',
    'Accept the current terms and privacy policy.': 'وافق على الشروط وسياسة الخصوصية الحالية.',
    'No policy has been published.': 'لم تُنشر الشروط وسياسة الخصوصية بعد.',
    'Verify your email first. The link is in your inbox.': 'أكّد بريدك الإلكتروني أولاً. ستجد الرابط في بريدك.',
    'A verified email is required to register.': 'أكّد بريدك الإلكتروني أولاً. ستجد الرابط في بريدك.',
    'A ban reason is required.': 'اكتب سبب الحظر.',
    'Administrator role required.': 'يتطلب هذا الإجراء صلاحية المدير.',
    'Moderator or administrator role required.': 'يتطلب هذا الإجراء صلاحية المشرف أو المدير.',
    'Cannot ban the last active administrator.': 'لا يمكن حظر آخر مدير نشط.',
    'Cannot remove the last active administrator.': 'لا يمكن إزالة صلاحية آخر مدير نشط.',
    'Cannot delete the last active administrator.': 'لا يمكن حذف حساب آخر مدير نشط.',
    'Use an integer cursor.': 'رقم الصفحة غير صالح.',
    # Organizer applications
    'Organizer role already approved.': 'لديك صفة المنظّم بالفعل.',
    'An application is already open.': 'لديك طلب قيد المراجعة بالفعل.',
    'Another reviewer holds the lock.': 'يراجع مشرف آخر هذا الطلب حالياً.',
    'Claim this review before deciding.': 'ابدأ المراجعة أولاً ثم اتخذ القرار.',
    'Credential was deleted.': 'حُذف ملف الإثبات.',
    'Credential unavailable.': 'ملف الإثبات غير متاح.',
    'Invalid credential reference.': 'تعذر العثور على ملف الإثبات.',
    # Files
    'Maximum size is 5 MB.': 'الحد الأقصى لحجم الملف 5 ميغابايت.',
    'Maximum upload size is 5 MB.': 'الحد الأقصى لحجم الملف 5 ميغابايت.',
    'Empty file or exceeds 5 MB.': 'الملف فارغ أو يتجاوز 5 ميغابايت.',
    'Empty or oversized file.': 'الملف فارغ أو أكبر من المسموح.',
    'Upload exceeds the allowed size.': 'الملف أكبر من المسموح.',
    'Upload a valid JPEG, PNG or PDF.': 'اختر ملف JPEG أو PNG أو PDF صالحاً.',
    'Upload a valid JPEG, PNG or WEBP image.': 'اختر صورة JPEG أو PNG أو WEBP صالحة.',
    'Upload a valid, unencrypted PDF.': 'اختر ملف PDF صالحاً وغير محمي بكلمة مرور.',
    'Invalid, encrypted or oversized PDF document.': 'ملف PDF غير صالح أو محمي بكلمة مرور أو كبير جداً.',
    'Invalid file reference.': 'تعذر العثور على الملف.',
    'This attachment is private.': 'هذا المرفق خاص.',
    'Attachment is unavailable.': 'المرفق غير متاح.',
    'Do not repeat an attachment.': 'أُضيف المرفق نفسه أكثر من مرة.',
    'Attachment type does not match its field.': 'نوع المرفق غير مناسب لهذا الحقل.',
    "Cannot attach another account's private upload.": 'لا يمكنك إرفاق ملف خاص بحساب آخر.',
    'PDF export is currently unavailable. Contact the administrator.': 'تصدير PDF غير متاح حالياً. تواصل مع المدير.',
    'Choose csv or pdf.': 'اختر CSV أو PDF.',
    # Registration, dates and reminders
    'Registration is closed.': 'أُغلق التسجيل في هذا الموعد.',
    'Registration is closed for this series.': 'أُغلق التسجيل في مواعيد هذه الفعالية.',
    'No future occurrences are available.': 'لا توجد مواعيد قادمة لهذه الفعالية.',
    'Cancellation cutoff has passed.': 'انتهت مهلة إلغاء التسجيل.',
    'Reconfirmation is unavailable or expired.': 'انتهت مهلة إعادة التأكيد أو لم تعد متاحة.',
    'Only your own registration can be cancelled.': 'يمكنك إلغاء تسجيلك أنت فقط.',
    'Archived registrations are read-only.': 'لا يمكن تعديل تسجيل في موعد مؤرشف.',
    'Archived registrations are read-only for organizers.': 'لا يمكن للمنظّم تعديل تسجيلات المواعيد المؤرشفة.',
    'Removal reason is required.': 'اكتب سبب إزالة التسجيل.',
    'Only the organizer, admin or authorized steward can access registrants.':
        'قائمة المسجلين متاحة للمنظّم أو المدير أو المشرف المكلّف فقط.',
    'Choose registered, pending_reconfirm or waitlisted.': 'اختر حالة تسجيل صالحة.',
    'Only the organizer or a moderator can cancel this occurrence.': 'لا يمكن إلغاء هذا الموعد إلا للمنظّم أو المشرف.',
    'Only the organizer or a moderator can reschedule this occurrence.': 'لا يمكن تغيير هذا الموعد إلا للمنظّم أو المشرف.',
    'Archived occurrences cannot be cancelled.': 'لا يمكن إلغاء موعد مؤرشف.',
    'Archived or cancelled occurrences cannot be rescheduled.': 'لا يمكن تغيير موعد ملغى أو مؤرشف.',
    'New start must be in the future.': 'اختر موعداً جديداً في المستقبل.',
    'Reminders require an upcoming occurrence.': 'يمكن ضبط التذكير للمواعيد القادمة فقط.',
    'Choose a reminder time that has not already passed.': 'فات وقت هذا التذكير. اختر وقتاً أقرب إلى بداية الفعالية.',
    'Statistics require admin authority or organizer ownership.': 'الإحصاءات متاحة للمنظّم أو المدير فقط.',
    # Events and services
    'Use a valid date and time with a UTC offset.': 'أدخل تاريخاً ووقتاً صالحين.',
    'Include a UTC offset, e.g. +03:00 or Z.': 'أدخل تاريخاً ووقتاً صالحين مع فرق التوقيت.',
    'Use an IANA time-zone name.': 'اختر منطقة زمنية صالحة، مثل Asia/Damascus.',
    'Use a valid IANA time zone.': 'اختر منطقة زمنية صالحة، مثل Asia/Damascus.',
    'Choose an enabled country.': 'اختر دولة متاحة.',
    'Choose a country ID.': 'اختر دولة متاحة.',
    'Choose a city ID.': 'اختر مدينة متاحة.',
    'Choose event IDs separated by commas.': 'روابط الفعاليات غير صالحة.',
    'Choose a city in this country.': 'اختر مدينة في هذه الدولة.',
    'The city must belong to the selected country.': 'اختر مدينة في هذه الدولة.',
    'Choose enabled categories without duplicates.': 'اختر تخصصات متاحة دون تكرار.',
    'Choose an enabled currency.': 'اختر عملة متاحة.',
    'Choose one currency for price sorting.': 'اختر عملة واحدة للترتيب حسب السعر.',
    'Supply both price and currency, or neither.': 'أدخل السعر والعملة معاً، أو اتركهما فارغين.',
    'Use a valid international phone number.': 'أدخل رقم هاتف صالحاً مع رمز الدولة.',
    'Map coordinates must be finite numbers.': 'أدخل إحداثيات صالحة.',
    'Supply both map coordinates.': 'أدخل خط العرض وخط الطول معاً.',
    'A service requires a city and map position.': 'اختر المدينة وحدد مكان نقطة الخدمة على الخريطة.',
    'Use local HH:MM times.': 'أدخل الوقت بصيغة مثل 09:00.',
    'A range must have a nonzero duration.': 'يجب أن يختلف وقت البداية عن وقت النهاية.',
    'Working-hour ranges overlap.': 'تتداخل ساعات العمل. راجع الأوقات.',
    'An online event needs a link.': 'أضف رابط الحضور عبر الإنترنت.',
    'Choose a service venue or supply city, address and map position.':
        'اختر نقطة خدمة، أو أدخل المدينة والعنوان والموقع على الخريطة.',
    'Choose a published service venue.': 'اختر نقطة خدمة منشورة.',
    'Event country/city must match its service venue.': 'يجب أن تطابق دولة الفعالية ومدينتها موقع نقطة الخدمة.',
    'Deadline cannot follow event start.': 'يجب أن ينتهي التسجيل قبل بداية الفعالية.',
    'A non-recurring event has one occurrence.': 'للفعالية غير المتكررة موعد واحد فقط.',
    'A recurrence falls in a daylight-saving gap; choose another local time.':
        'يقع أحد المواعيد في ساعة غير موجودة بسبب التوقيت الصيفي. اختر وقتاً آخر.',
    'A recurrence has an ambiguous local time; choose another local time.':
        'يقع أحد المواعيد في ساعة تتكرر مرتين بسبب تغيير التوقيت. اختر وقتاً آخر.',
    'Only organizers with moderator/admin authority may create past events.':
        'لا يمكن إنشاء فعالية بموعد ماضٍ إلا لمنظّم لديه صلاحية إشراف.',
    'Cannot submit a past event.': 'لا يمكن إرسال فعالية بموعد ماضٍ.',
    'Use occurrence rescheduling to change a published schedule.': 'لتغيير موعد منشور، افتح الموعد واختر «تغيير الموعد».',
    'Remove registrations before lowering capacity below occupied seats.':
        'عدد المسجلين أكبر من السعة الجديدة. أزل بعض التسجيلات أولاً.',
    'Proposed capacity is below current occupied seats.': 'السعة المقترحة أقل من عدد المقاعد المحجوزة.',
    'Organizer role required, including for moderators and administrators.':
        'تحتاج إلى صفة المنظّم، حتى إن كنت مشرفاً أو مديراً.',
    'Only your own items can be changed.': 'يمكنك تعديل محتواك فقط.',
    'Only public templates or your own items can be duplicated.': 'يمكنك نسخ الفعاليات المنشورة أو فعالياتك فقط.',
    'This item is hidden, deleted or currently locked for review.':
        'هذا المحتوى مخفي أو محذوف أو قيد المراجعة، ولا يمكن تعديله الآن.',
    'Archived events are read-only for organizers.': 'لا يمكن للمنظّم تعديل الفعاليات المؤرشفة.',
    'This item is not public.': 'هذا المحتوى غير متاح.',
    'No public organizer profile exists.': 'لا توجد صفحة عامة لهذا المنظّم.',
    'Use a positive page number.': 'رقم الصفحة غير صالح.',
    'Describe the report.': 'اكتب سبب البلاغ.',
    # Moderation
    'Another reviewer holds this lock.': 'يراجع مشرف آخر هذا المحتوى حالياً.',
    'Another reviewer holds this lock; an admin must unlock it first.':
        'يراجع مشرف آخر هذا المحتوى. يجب أن يفك المدير القفل أولاً.',
    'Restore the item before editing.': 'استعد المحتوى قبل تعديله.',
    'Restoration is available for three days after deletion.': 'تتاح الاستعادة لثلاثة أيام فقط بعد الحذف.',
    'Deleted items cannot be hidden.': 'لا يمكن إخفاء محتوى محذوف.',
    'Item is not hidden.': 'هذا المحتوى غير مخفي.',
    # Notifications and app settings
    'Set both quiet-hour times to different values, or clear both.':
        'أدخل بداية ساعات الهدوء ونهايتها بوقتين مختلفين، أو اتركهما فارغين.',
    'Quiet hours use local clock times without an offset.': 'أدخل ساعات الهدوء بالتوقيت المحلي، مثل 22:00.',
    'Invalid device token.': 'تعذر تسجيل هذا الجهاز للإشعارات.',
    'Remove an old device before adding another.': 'أزل جهازاً قديماً قبل إضافة جهاز آخر.',
    'Expiry must be in the next 30 days.': 'يجب أن ينتهي الإعلان خلال 30 يوماً.',
    'Select a country and a city belonging to it, if specified.': 'اختر دولة، ومدينة تابعة لها إن أردت.',
    'Location filters require the location audience.': 'لتحديد الدولة أو المدينة، اختر الجمهور «حسب المكان».',
    'Daily announcement limit reached (UTC day).': 'بلغت الحد اليومي للإعلانات. حاول غداً.',
    'Use an HTTPS download URL.': 'أدخل رابط تنزيل يبدأ بـ https.',
}

# Pattern, English wording (None keeps the original), Arabic wording.
PATTERNS = [(re.compile(pattern), english, arabic) for pattern, english, arabic in (
    (r'No \w+ matches the given query\.', 'This was not found or is no longer available.', 'لم نعثر على هذا المحتوى، أو لم يعد متاحاً.'),
    (r'Minimum length is (\d+)\.', None, r'أقل طول مسموح \1 أحرف.'),
    (r'Maximum length is (\d+)\.', None, r'أقصى طول مسموح \1 حرفاً.'),
    (r'Invalid registration transition: .*', 'This registration can no longer be changed.', 'لم يعد ممكناً تغيير حالة هذا التسجيل.'),
)]


def translated(text, language=None):
    """The wording to show for one API message; unknown text is returned unchanged."""
    arabic = (language or get_language() or 'ar').startswith('ar')
    if arabic and text in ARABIC:
        return ARABIC[text]
    for pattern, english, wording in PATTERNS:
        match = pattern.fullmatch(text)
        if match:
            return match.expand(wording) if arabic else (english or text)
    return text


def localize(value):
    if isinstance(value, dict):
        return {key: localize(entry) for key, entry in value.items()}
    if isinstance(value, (list, tuple)):
        return [localize(entry) for entry in value]
    if isinstance(value, ErrorDetail):
        return ErrorDetail(translated(str(value)), code=value.code)
    return value


def wait_text(seconds, arabic):
    minutes = max(1, ceil((seconds or 60) / 60))
    if not arabic:
        return f'Too many attempts. Try again in {minutes} minute{"" if minutes == 1 else "s"}.'
    duration = ('دقيقة' if minutes == 1 else 'دقيقتين' if minutes == 2
        else f'{minutes} دقائق' if minutes <= 10 else f'{minutes} دقيقة')
    return f'محاولات كثيرة. حاول مجدداً بعد {duration}.'


def exception_handler(exc, context):
    response = default_handler(exc, context)
    if response is None:
        return None
    if isinstance(exc, Throttled):
        text = wait_text(exc.wait, (get_language() or 'ar').startswith('ar'))
        response.data = {'detail': ErrorDetail(text, code='throttled')}
    else:
        response.data = localize(response.data)
    return response
