"""Arabic/English dashboard vocabulary, independent of API field names."""
LABELS = {
    'email':('البريد الإلكتروني','Email'), 'password':('كلمة المرور','Password'),
    'current_password':('كلمة المرور الحالية','Current password'), 'name':('الاسم','Name'),
    'title':('العنوان','Title'), 'description':('الوصف','Description'), 'language':('اللغة','Language'),
    'country_id':('الدولة','Country'), 'city_id':('المدينة / البلدة','City / town'),
    'category_ids':('التخصصات والمواضيع','Specialties and topics'), 'time_zone':('المنطقة الزمنية','Time zone'),
    'latitude':('خط العرض','Latitude'), 'longitude':('خط الطول','Longitude'),
    'contact_person':('جهة الاتصال','Contact person'), 'contact_scope':('نوع جهة الاتصال','Contact scope'),
    'phone':('الهاتف مع رمز الدولة','Phone including country code'), 'type':('نوع نقطة الخدمة','Service type'),
    'address':('العنوان المكاني','Address'), 'price':('السعر التقريبي','Approximate price'),
    'currency_id':('العملة','Currency'), 'speaker_name':('اسم المحاضر','Speaker'), 'topic':('الموضوع','Topic'),
    'mode':('طريقة الحضور','Attendance'), 'online_url':('رابط الحضور عبر الإنترنت','Online meeting link'),
    'registration_contact':('جهة اتصال التسجيل','Registration contact'), 'registration_url':('رابط التسجيل الخارجي','External registration link'),
    'service_id':('نقطة الخدمة المستضيفة','Service venue'), 'starts_at':('موعد البداية','Starts'),
    'duration_minutes':('المدة بالدقائق','Duration in minutes'), 'seat_limit':('عدد المقاعد','Seat limit'),
    'registration_deadline':('آخر موعد للتسجيل','Register by'),
    'cancellation_cutoff_minutes':('إغلاق الإلغاء قبل البداية بالدقائق','Cancellation cutoff minutes before start'),
    'recurrence':('التكرار','Recurrence'), 'occurrence_count':('عدد المواعيد','Number of occurrences'),
    'reason':('السبب','Reason'), 'text':('الرسالة','Message'), 'workplace':('مكان العمل','Workplace'),
    'credential':('إثبات مهني خاص، حتى 5 ميغابايت','Private credential, up to 5 MB'),
    'approved':('الموافقة','Approve'), 'role':('الدور','Role'), 'enabled':('تفعيل','Enabled'),
    'banned':('حظر الحساب','Ban account'), 'consent':('أوافق على الشروط وسياسة الخصوصية','I accept Terms and Privacy'),
    'active':('متاح للاختيار','Available for selection'), 'name_ar':('الاسم بالعربية','Arabic name'),
    'name_en':('الاسم بالإنجليزية','English name'), 'code':('الرمز الدولي','International code'),
    'bio':('نبذة مهنية','Professional bio'), 'offset_minutes':('موعد التذكير','Remind me'),
    'reminders':('تذكيرات الفعاليات','Event reminders'), 'announcements':('الإعلانات','Announcements'),
    'followed_events':('فعاليات المتابعات','Followed events'), 'follow_delivery':('تواتر المتابعات','Follow delivery'),
    'quiet_start':('بداية ساعات الهدوء','Quiet hours start'), 'quiet_end':('نهاية ساعات الهدوء','Quiet hours end'),
    'audience':('الجمهور','Audience'), 'expires_at':('انتهاء الإعلان','Announcement ends'),
    'support_email':('بريد الدعم','Support email'), 'apk_download_url':('رابط تنزيل التطبيق','APK download URL'),
    'guide_ar':('دليل المنظّم بالعربية','Arabic organizer guide'), 'guide_en':('دليل المنظّم بالإنجليزية','English organizer guide'),
    'title_ar':('العنوان بالعربية','Arabic title'), 'title_en':('العنوان بالإنجليزية','English title'),
    'body_ar':('الرسالة بالعربية','Arabic message'), 'body_en':('الرسالة بالإنجليزية','English message'),
    'terms_ar':('الشروط بالعربية','Arabic terms'), 'terms_en':('الشروط بالإنجليزية','English terms'),
    'privacy_ar':('الخصوصية بالعربية','Arabic privacy'), 'privacy_en':('الخصوصية بالإنجليزية','English privacy'),
    'action':('الإجراء','Action'), 'image_files':('صور جديدة','New photos'), 'pdf_file':('ملف PDF اختياري','Optional PDF'),
    'photo_file':('الصورة الشخصية','Profile photo'),
    'apk_version_code':('رقم إصدار تطبيق أندرويد','Android version code'),
    'hours':('ساعات العمل','Working hours'), 'image_ids':('الصور','Photos'), 'pdf_id':('ملف PDF','PDF'),
    'photo_id':('الصورة الشخصية','Profile photo'), 'file':('الملف','File'), 'item_id':('المحتوى','Item'),
    'country':('الدولة','Country'), 'city':('المدينة','City'), 'category':('التخصص أو الموضوع','Category'),
    'currency':('العملة','Currency'), 'sort':('الترتيب','Sort'), 'status':('الحالة','Status'),
    'starts_from':('من تاريخ','From date'), 'starts_until':('إلى تاريخ','To date'),
    'region_ar':('المحافظة بالعربية','Region in Arabic'), 'region_en':('المحافظة بالإنجليزية','Region in English'),
    'district_ar':('المنطقة بالعربية','District in Arabic'), 'district_en':('المنطقة بالإنجليزية','District in English'),
    'views':('المشاهدات','Views'), 'users':('الحسابات','Accounts'), 'active_users':('الحسابات النشطة','Active accounts'),
    'banned_users':('الحسابات المحظورة','Banned accounts'), 'events':('الفعاليات','Events'),
    'services':('نقاط الخدمة','Service points'), 'unresolved_reports':('بلاغات مفتوحة','Open reports'),
    'revision_id':('رقم النسخة','Version'), 'added':('عدد الإضافات','Added'), 'format':('الصيغة','Format'),
    'kind':('النوع','Type'),
}
CHOICES = {
    'ar':('العربية','Arabic'), 'en':('الإنجليزية','English'), 'personal':('شخصية','Personal'),
    'organization':('مؤسسية','Organizational'), 'clinic':('عيادة','Clinic'), 'center':('مركز','Center'),
    'contact_office':('جهة اتصال / مكتب','Contact / office'), 'service_at_place':('خدمة في مكان','Service at a place'),
    'online':('عبر الإنترنت','Online'), 'in_person':('حضوري','In person'), 'both':('حضوري وعبر الإنترنت','Both'),
    'none':('دون تكرار','None'), 'weekly':('أسبوعي','Weekly'), 'monthly':('شهري','Monthly'),
    'instant':('فوري','Instant'), 'daily':('ملخص يومي','Daily digest'), 'everyone':('الجميع','Everyone'),
    'organizers':('المنظّمون','Organizers'), 'location':('حسب المكان','By location'),
    'organizer':('منظّم','Organizer'), 'moderator':('مشرف','Moderator'), 'admin':('مدير','Admin'),
    'dismiss':('تجاهل البلاغ','Dismiss report'), 'hide':('إخفاء المحتوى','Hide item'), 'warn':('تنبيه المنظّم','Warn organizer'),
    'spam':('محتوى مزعج','Spam'), 'wrong_info':('معلومات خاطئة أو مزيفة','Wrong/fake information'), 'other':('غير ذلك','Other'),
    'pending':('بانتظار المراجعة','Pending review'), 'approved':('منشور','Published'), 'rejected':('مرفوض','Rejected'),
    'pending_changes':('تعديلات بانتظار المراجعة','Changes pending'), 'hidden':('مخفي','Hidden'),
    'soft_deleted':('محذوف مؤقتاً','Temporarily deleted'), 'registered':('مسجّل','Registered'),
    'waitlisted':('قائمة الانتظار','Waitlisted'), 'pending_reconfirm':('بانتظار إعادة التأكيد','Reconfirmation needed'),
    'cancelled':('ملغى','Cancelled'), 'archived':('أرشيف','Archived'), 'closed':('التسجيل مغلق','Registration closed'),
    'event':('فعالية','Event'), 'service':('نقطة خدمة','Service point'), 'regular':('مستخدم','User'),
    'image':('صورة','Photo'), 'pdf':('ملف PDF','PDF'), 'csv':('ملف CSV','CSV'),
}
# Badge colour per state. Anything else stays neutral.
TONES = {
    'approved':'good', 'registered':'good', 'pending':'warn', 'pending_changes':'warn', 'waitlisted':'warn',
    'pending_reconfirm':'warn', 'rejected':'bad', 'hidden':'bad', 'soft_deleted':'bad', 'cancelled':'bad',
}
AUDIT = {
    'account.self_delete':('حذف حسابه','Deleted their own account'), 'admin.bootstrap':('أُنشئ أول مدير','First administrator created'),
    'announcement.create':('أرسل إعلاناً','Sent an announcement'), 'announcements.read':('اطّلع على الإعلانات','Viewed announcements'),
    'app_settings.edit':('عدّل إعدادات التطبيق','Changed app settings'), 'app_settings.read':('اطّلع على إعدادات التطبيق','Viewed app settings'),
    'audit.read':('اطّلع على سجل التدقيق','Viewed the audit log'), 'category.edit':('عدّل تخصصاً','Edited a category'),
    'city.edit':('عدّل مدينة','Edited a city'), 'city.read':('اطّلع على مدينة','Viewed a city'),
    'event.cancel':('ألغى موعد فعالية','Cancelled an event date'), 'event.reschedule':('غيّر موعد فعالية','Rescheduled an event'),
    'event.registrants_export':('نزّل قائمة المسجلين','Exported registrants'), 'event.registrants_read':('اطّلع على المسجلين','Viewed registrants'),
    'event.stats_read':('اطّلع على إحصاءات فعالية','Viewed event statistics'), 'feedback.read':('اطّلع على الملاحظات','Viewed feedback'),
    'item.approve':('وافق على محتوى','Approved an item'), 'item.reject':('رفض محتوى','Rejected an item'),
    'item.attachment_read':('فتح مرفقاً','Opened an attachment'), 'item.attachment_upload':('رفع مرفقاً','Uploaded an attachment'),
    'item.create':('أضاف محتوى','Created an item'), 'item.edit':('عدّل محتوى','Edited an item'),
    'item.hide':('أخفى محتوى','Hid an item'), 'item.unhide':('أظهر محتوى','Unhid an item'),
    'item.delete':('حذف محتوى مؤقتاً','Deleted an item'), 'item.delete_noop':('حاول حذف محتوى محذوف','Tried to delete a deleted item'),
    'item.restore':('استعاد محتوى','Restored an item'), 'item.hard_delete':('حُذف محتوى نهائياً','Item permanently deleted'),
    'item.dashboard_manage_read':('اطّلع على إدارة المحتوى','Viewed content management'),
    'item.review_claim':('بدأ مراجعة محتوى','Claimed a review'), 'item.review_unlock':('فك قفل مراجعة','Unlocked a review'),
    'item.review_queue_read':('اطّلع على قائمة المراجعة','Viewed the review queue'), 'item.review_read':('فتح مراجعة','Opened a review'),
    'locations.seed':('حُمّلت قائمة الأماكن','Loaded the place list'), 'notification.device_register':('سجّل جهازاً','Registered a device'),
    'notification.device_remove':('أزال جهازاً','Removed a device'), 'notification.preferences_edit':('عدّل تفضيلات الإشعارات','Changed notification preferences'),
    'notification.organizer.follow':('تابع منظّماً','Followed an organizer'), 'notification.organizer.unfollow':('ألغى متابعة منظّم','Unfollowed an organizer'),
    'notification.category.follow':('تابع تخصصاً','Followed a category'), 'notification.category.unfollow':('ألغى متابعة تخصص','Unfollowed a category'),
    'organizer.profile_edit':('عدّل ملفه المهني','Edited their organizer profile'),
    'organizer_request.claim':('بدأ مراجعة طلب منظّم','Claimed an application'), 'organizer_request.unlock':('فك قفل طلب منظّم','Unlocked an application'),
    'organizer_request.approved':('قبل طلب منظّم','Approved an application'), 'organizer_request.rejected':('رفض طلب منظّم','Rejected an application'),
    'organizer_request.queue_read':('اطّلع على طلبات المنظّمين','Viewed applications'), 'organizer_request.credential_read':('فتح ملف إثبات','Opened a credential'),
    'policy.publish':('نشر الشروط والخصوصية','Published Terms and Privacy'), 'registration.remove':('أزال تسجيلاً','Removed a registration'),
    'report.dismiss':('تجاهل بلاغاً','Dismissed a report'), 'report.hide':('أخفى محتوى بسبب بلاغ','Hid a reported item'),
    'report.warn':('نبّه منظّماً','Warned an organizer'), 'reports.read':('اطّلع على البلاغات','Viewed reports'),
    'role.grant':('منح صلاحية','Granted a role'), 'role.remove':('سحب صلاحية','Removed a role'),
    'statistics.read':('اطّلع على الإحصاءات','Viewed statistics'), 'user.ban':('حظر حساباً','Banned an account'),
    'user.unban':('ألغى حظر حساب','Unbanned an account'), 'user.delete':('حذف حساباً','Deleted an account'), 'users.list':('اطّلع على الحسابات','Viewed accounts'),
}


def word(language, arabic, english):
    return arabic if language == 'ar' else english


def label(name, language):
    """The caption of a field. Unknown names are at least readable."""
    return word(language, *LABELS.get(name, CHOICES.get(name, (name.replace('_', ' '),)*2)))


def choice(value, language):
    """The wording of a stored value. `approved` is a state here, not the review form's checkbox."""
    value = str(value)
    return word(language, *CHOICES.get(value, (value.replace('_', ' '),)*2))


def audited(action, language):
    return word(language, *AUDIT.get(action, (action.replace('_', ' ').replace('.', ' · '),)*2))
