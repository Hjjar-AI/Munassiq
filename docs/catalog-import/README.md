# Contribute events and services | المساهمة بإدراج الفعاليات والخدمات

Use the [Excel](listings-template.xlsx), [Markdown](listings-template.md), or [CSV](listings-template.csv) template. Replace the two examples. You can put up to 100 listings in one file. Send your file to the person who manages the catalog.

استخدم [قالب Excel](listings-template.xlsx) أو [قالب Markdown](listings-template.md) أو [قالب CSV](listings-template.csv). استبدل المثالين ببيانات موثوقة، ويمكنك إضافة ما يصل إلى 100 إدراج في الملف الواحد. أرسل الملف إلى مسؤول الدليل.

## Required and optional fields | الحقول المطلوبة والاختيارية

These are the fields needed to import and save a draft. The catalog manager can fill in any extra details the publishing form requires.

توضح القائمة ما يلزم لاستيراد المسودة وحفظها. يمكن لمسؤول الدليل إكمال أي تفاصيل إضافية يطلبها نموذج النشر.

The Excel headers use **blue** for fields required on every row, **purple** for the event start time, and **green** for optional fields. The start-time cell turns purple when you select `event` for that row.

في Excel، يشير **الأزرق** إلى الحقول المطلوبة في كل صف، و**البنفسجي** إلى وقت بدء الفعالية، و**الأخضر** إلى الحقول الاختيارية. تُظلّل خلية وقت البدء بالبنفسجي عند اختيار `event` في الصف.

| Field · الحقل | Event · فعالية | Service · خدمة |
| --- | --- | --- |
| `kind` | Required · مطلوب (`event`) | Required · مطلوب (`service`) |
| `title` | Required · مطلوب | Required · مطلوب |
| `starts_at` | Required · مطلوب | Leave blank · اتركه فارغًا |
| `ends_at`, `speaker`, `topic` | Optional · اختياري | Leave blank · اتركها فارغة |
| `online_url`, `registration_url` | Optional · اختياري | Leave blank · اتركهما فارغين |
| `service_type` | Leave blank · اتركه فارغًا | Optional · اختياري |
| `description`, `location`, `phone`, `source_url` | Optional · اختياري | Optional · اختياري |
| `latitude`, `longitude` | Optional pair · اختياريان معًا | Optional pair · اختياريان معًا |

In Markdown, the `## Event` or `## Service` heading supplies `kind`. Enter both coordinates or leave both blank.

في Markdown، يحدد العنوان `## Event` أو `## Service` نوع الإدراج (`kind`). أدخل الإحداثيين معًا أو اتركهما فارغين.

**If you’re suggesting a service**, try to include its name, city or address, what it offers, and a public source link. These details help the catalog manager verify it and distinguish services with similar names.

**إذا كنت تقترح خدمةً**، حاول ذكر اسمها ومدينتها أو عنوانها وما تقدمه، وأرفق رابطًا عامًا للمصدر. تساعد هذه التفاصيل مسؤول الدليل على التحقق من الخدمة وتمييزها عن الخدمات ذات الأسماء المشابهة.

## CSV in either Android edition | استخدام CSV في إصدارَي أندرويد

Save as comma-separated UTF-8. Keep `kind` and `title` in the header and use
the template's other field names. Quoted cells can include commas, quotes,
and line breaks. Use the contributor template for draft import and the existing
JSON workflow for moving a complete Telegram catalog.

احفظ الملف بترميز UTF-8 واستخدم الفاصلة للفصل بين الحقول. أبقِ عمودَي
`kind` و`title` واستخدم أسماء الحقول الموجودة في القالب. يُستخدم هذا
القالب لاستيراد المسودات، ويُستخدم JSON لنقل دليل تلغرام كامل.

For an offline check of a CSV against a column contract, see [Contributor CSV preflight](https://github.com/Hjjar-AI/Notes/blob/Final/tools/data-import/README.md). The Android importer applies the listing-specific validation described here.

## Instructions for contributors

- In Excel, fill one row per listing. Keep the first worksheet and its column names. Use `event` or `service` in the `kind` column. In Markdown, start each entry with `## Event` or `## Service` and keep the field names from the template.
- Enter the title under `title`. Use `description` for what the organization offers or what the event covers. Put the venue or public address under `location` and include the city if known so the Telegram City filter can find the listing. Use `source_url` for an HTTPS page where the catalog manager can verify the information.
- For events, enter `starts_at`. Use `YYYY-MM-DD HH:MM` in Damascus time, or include an explicit offset such as `2027-01-20T14:00:00+03:00`. If you know the end time, put it under `ends_at`. Speaker, topic, meeting link, and registration link are optional. Keep dates and phone numbers as text in Excel.
- For services, you can enter `clinic`, `center`, `contact_office`, or `service_at_place` in `service_type`. Leave event fields blank.
- Include coordinates only if you can verify both latitude and longitude. Get permission before listing someone's contact details. Leave uncertain fields blank and keep patient information out of the file.

## تعليمات للمساهمين

- في Excel، خصص صفًا لكل إدراج وأبقِ الورقة الأولى وأسماء الأعمدة كما هي. اكتب `event` للفعالية أو `service` للخدمة في عمود `kind`. في Markdown، ابدأ كل إدراج بسطر `## Event` أو `## Service` وأبقِ أسماء الحقول كما هي.
- ضع الاسم في `title` والوصف في `description` والمكان أو العنوان العام في `location`. أضف اسم المدينة إن كان معروفًا ليظهر الإدراج عند التصفية حسب المدينة في إصدار تيليغرام. استخدم `source_url` لإضافة رابط HTTPS عام يمكن لمسؤول الدليل الرجوع إليه للتحقق.
- أدخل بداية الفعالية في `starts_at` بصيغة `YYYY-MM-DD HH:MM` بتوقيت دمشق، ونهايتها في `ends_at` إذا كانت معروفة. أدخل التواريخ وأرقام الهاتف كنص في Excel.
- للخدمات، استخدم أحد الخيارات الموجودة في القالب في حقل `service_type` واترك حقول الفعاليات فارغة.
- أدخل الإحداثيات إذا تأكدت من خط العرض وخط الطول. استأذن صاحب بيانات الاتصال قبل إضافتها، واترك البيانات غير المؤكدة فارغة. لا تُدرج بيانات المرضى.

## Convert an older file | تحويل ملف قديم

Use the [conversion instructions and reusable prompt](conversion.md).

## What happens after import

In Telegram, editors open **You → Settings → Admin tools → Import listings**. Selected entries go into the catalog draft and still need the normal review and publication. In the Django-backed Android app, organizers open **You → Imported drafts**. The app saves the selected entries locally. Open each draft, complete the location and category pickers and any required details, then submit it for the usual moderation.

A warning flags names close to another entry of the same type. Check the source links, addresses, and dates before keeping both records.
