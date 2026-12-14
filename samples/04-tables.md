<!-- viewer-check: katex-errors=0 mermaid-errors=0 -->
# الجداول

جرّب الإعداد *الجداول العريضة*: **عرض الشاشة** (الأعمدة الأطول تُضيَّق أولاً)، و**الشاشة ×** بمعامل،
و**تمرير**. واضغط مطوّلاً على رأس عمود (أو انقر بالزر الأيمن) لتغيير عرضه.

## جدول صغير لا يتغيّر

| الاسم | العدد |
| --- | --- |
| أ | 1 |
| ب | 2 |

## المحاذاة

| يمين | وسط | يسار | افتراضي |
| ---: | :---: | :--- | --- |
| 1 | 2 | 3 | 4 |
| نص أطول قليلاً | وسط | left | default |

## جدول عريض بنص طويل

| المعرّف | الوصف | الملاحظة |
| --- | --- | --- |
| 1 | وصف طويل جداً يمتد عبر الشاشة كلها وما بعدها حتى لا يتسع له عرض الهاتف الضيق مهما صغر الخط، فيلتفّ على أسطر عدة | قصيرة |
| 2 | وصف متوسط الطول يحتاج سطرين على الهاتف | ملاحظة أطول قليلاً من الأولى |
| 3 | قصير | ملاحظة طويلة هي الأخرى تشرح ما في الصف الثالث بتفصيل يجعلها أطول من المعتاد |

## English wide table

| Step | What it delivered | Where |
| --- | --- | --- |
| P4.9 | Fit wide tables to the screen: long text wraps so the columns fit the width, the longest columns made narrower first | `web/src/core/tables.ts` |
| P4.4 | Side-by-side diff on wide screens, block by block for Markdown and line by line for code | `web/src/core/diff.ts` |
| P4.11 | Find in the open file, carried from the search in files | `web/src/viewer/find.ts` |

## أعمدة كثيرة

| ١ | ٢ | ٣ | ٤ | ٥ | ٦ | ٧ | ٨ | ٩ | ١٠ | ١١ | ١٢ |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| واحد | اثنان | ثلاثة | أربعة | خمسة | ستة | سبعة | ثمانية | تسعة | عشرة | أحد عشر | اثنا عشر |
| one | two | three | four | five | six | seven | eight | nine | ten | eleven | twelve |

## كلمات طويلة بلا مسافات

| الملف | المسار |
| --- | --- |
| شاشة الإعدادات | app/src/main/java/io/github/ehabshweiki/docsreader/ui/SettingsScreen.kt |
| عرض الجداول | io.github.ehabshweiki.docsreader.core.TableWidths.MAX_FILES |
| رابط | https://github.com/markdown-it/markdown-it/blob/master/lib/rules_block/table.mjs |

## محتوى غني في الخلايا

| النوع | مثال |
| --- | --- |
| تنسيق | **عريض** و*مائل* و~~مشطوب~~ |
| شيفرة | `val x = 1` |
| رابط | [الصفحة الأولى](README.md) |
| معادلة | $\frac{a}{b} + \sqrt{c}$ |
| خط عمودي مهرَّب | a \| b |
| خلية فارغة | |

## جدول مختلط الاتجاه

| Feature | الوصف بالعربية | Status |
| --- | --- | --- |
| Tables | ملاءمة الجداول العريضة لعرض الشاشة | ✅ |
| Search | البحث داخل الملف وفي الملفات | ✅ |
| Background | التحديث في الخلفية | ⬜ |

## جدولان متتاليان

| أ | ب |
| --- | --- |
| 1 | 2 |

| ج | د |
| --- | --- |
| 3 | 4 |
