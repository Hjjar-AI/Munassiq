# Convert an older catalog file

[Contributor instructions](README.md)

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
