# Contribute events and services | المساهمة بإدراج الفعاليات والخدمات

Use either [the Excel template](listings-template.xlsx) or [the Markdown template](listings-template.md). Replace the two examples. You can put up to 100 listings in one file. Send your file to the person who manages the catalog.

استخدم [قالب Excel](listings-template.xlsx) أو [قالب Markdown](listings-template.md). استبدل المثالين ببيانات موثوقة، ويمكنك إضافة ما يصل إلى 100 إدراج في الملف الواحد. أرسل الملف إلى مسؤول الدليل.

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

## Convert an older file with AI | تحويل ملف قديم بمساعدة الذكاء الاصطناعي

Give the AI the old file and this guide, then copy the prompt below. The prompt contains the complete Markdown format. Attach the Excel template only if you want an Excel file back.

أرفق الملف القديم وهذا الدليل بأداة الذكاء الاصطناعي، ثم انسخ التعليمات التالية. صيغة Markdown كاملة ضمن التعليمات. أرفق قالب Excel فقط إذا أردت الحصول على ملف Excel.

```text
Convert the attached old file into a UTF-8 Markdown (.md) import file for
Munassiq. Use the structure below. If I explicitly request Excel and attach a
workbook, fill its first worksheet instead.

- Use the supplied file as your source. Preserve the original language and
  spelling of names, addresses, and descriptions. Leave unknown optional fields
  blank. Exclude patient information, private notes, and contact information
  that is not intended for public listing.
- Include only entries with a clear title and listing type (event or service).
  An event also needs a confirmed start date and time. If any of these are
  missing or ambiguous, put the entry in a separate review list with the
  source row or page and the detail I need to confirm.
- Use YYYY-MM-DD HH:MM for times confirmed to be in Damascus. For other
  confirmed time zones, include the numeric offset, for example
  2027-01-20T14:00:00+03:00. Do not assign a time zone when the source is
  unclear. Include an end time only when it is confirmed and after the start.
- Follow the required/optional table. Leave event-only fields blank for
  services and service_type blank for events. Copy public HTTPS links
  from the source. Keep a coordinate pair only if both values are known.
  Preserve phone numbers as text, including any leading zero or plus sign.
- For Excel, fill the first worksheet of the .xlsx template. Keep the header
  names on row 1 and use one row per listing. Write dates, phone numbers,
  and other values as text or plain values. Do not copy formulas.
- For Markdown, use the exact headings and field keys below. Repeat the
  matching block once per listing. Put each key and its value on one line
  using "- key: value". Omit unknown optional fields or leave their values
  blank. The heading supplies kind, so omit a kind field in Markdown.
  Keep tables, code fences, commentary, and the review list outside the file.
- Use at most 100 listings per file and keep each file within 2 MB. Flag
  exact or similar names as possible duplicates in the separate review list.
  Do not merge or delete listings based only on a name match.

Markdown structure. Fill in the required values and repeat one block per
listing. Do not output an empty example block.

# Munassiq listings

## Event
- title:
- description:
- location:
- starts_at:
- ends_at:
- speaker:
- topic:
- phone:
- online_url:
- registration_url:
- latitude:
- longitude:
- source_url:

## Service
- title:
- description:
- location:
- phone:
- latitude:
- longitude:
- service_type:
- source_url:

Return the import file and a separate review list with the entries you
skipped, uncertain details, and possible duplicates.
```

## What happens after import

In Telegram, editors open **You → Settings → Admin tools → Import listings**. Selected entries go into the catalog draft and still need the normal review and publication. In the Django-backed Android app, organizers open **You → Imported drafts**. The app saves the selected entries locally. Open each draft, complete the location and category pickers and any required details, then submit it for the usual moderation.

A warning flags names close to another entry of the same type. Check the source links, addresses, and dates before keeping both records.
