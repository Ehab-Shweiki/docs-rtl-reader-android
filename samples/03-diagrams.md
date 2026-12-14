<!-- viewer-check: katex-errors=0 mermaid-errors=3 -->
# المخططات

تُرسم المخططات بـ Mermaid من ملفات التطبيق نفسه، داكنةً في السمة الداكنة، وتصغر لتسع العرض حتى نصف حجمها؛ وما
كان أعرض من ذلك يُمرَّر أفقياً كي يبقى نصه مقروءاً. في آخر الملف ثلاثة مخططات لا تُرسم عمداً: خريطة ذهنية ومخطط معمارية (ليسا في النسخة المضمّنة) ومخطط مكسور.

## المخطط الانسيابي

```mermaid
flowchart TD
  A[فتح المستودع] --> B{هل هو محدَّث؟}
  B -- نعم --> C([قراءة الملف])
  B -- لا --> D[[تحديث]]
  D --> C
  C --> E[(حفظ آخر قراءة)]
  subgraph S [المراجعة]
    F>كتابة تعليق] --> G{{إرسال إلى GitHub}}
  end
  C --> F
```

سلسلة أفقية طويلة لا تُقرأ لو صغرت لتسع الهاتف، فتُمرَّر أفقياً:

```mermaid
flowchart LR
  A --> B --> C --> D --> E --> F --> G --> H
```

## مخطط التسلسل

```mermaid
sequenceDiagram
  autonumber
  participant U as المستخدم
  participant A as التطبيق
  participant G as GitHub
  U->>A: يكتب تعليقاً على فقرة
  A->>A: يحفظه على الجهاز
  A->>G: يرسله تعليقَ مراجعة
  G-->>A: رقم التعليق
  Note over A,G: إن لم يتصل بقي في الطابور
  alt أُرسل
    A-->>U: علامة «أُرسل»
  else رُفض
    A-->>U: رسالة بالسبب
  end
```

## مخطط الأصناف

```mermaid
classDiagram
  class GitRepo {
    +String path
    +clone() void
    +fetch() void
    +searchText(rev, dir, matcher) TextFound
  }
  class TextMatcher {
    +SearchOptions options
    +find(line) LineMatch
  }
  GitRepo ..> TextMatcher : uses
  GitRepo "1" --> "*" TextHit : finds
```

## مخطط الحالات

```mermaid
stateDiagram-v2
  [*] --> مسودة
  مسودة --> في_الطابور: إرسال
  في_الطابور --> مُرسَل: اتصال
  في_الطابور --> مرفوض: خطأ
  مرفوض --> مسودة: تعديل
  مُرسَل --> [*]
```

## مخطط الكيانات والعلاقات

```mermaid
erDiagram
  REPOSITORY ||--o{ FILE : contains
  FILE ||--o{ COMMENT : has
  REPOSITORY {
    string name
    string branch
  }
  COMMENT {
    int line
    string body
  }
```

## مخطط جانت

```mermaid
gantt
  title المرحلة 4
  dateFormat YYYY-MM-DD
  axisFormat %d/%m
  tickInterval 1day
  section العرض
    الجداول        :done, t1, 2026-12-13, 1d
    جنباً إلى جنب  :done, t2, after t1, 1d
    المعادلات      :done, t3, after t2, 1d
  section البحث
    الخيارات       :done, s1, 2026-12-14, 1d
    داخل الملف     :active, s2, after s1, 1d
```

## المخطط الدائري

```mermaid
pie title لغات المشروع
  "Kotlin" : 62
  "TypeScript" : 30
  "Other" : 8
```

## رحلة المستخدم

```mermaid
journey
  title يوم مراجعة
  section الصباح
    قراءة التغييرات: 5: أنا
    كتابة التعليقات: 3: أنا
  section المساء
    الردود: 4: أنا, الفريق
```

## مخطط Git

```mermaid
gitGraph
  commit id: "P4.9"
  commit id: "P4.4"
  branch feature
  checkout feature
  commit id: "search"
  checkout main
  merge feature
  commit id: "P4.3"
```

## الخط الزمني

```mermaid
timeline
  title مراحل المشروع
  2026-12 : القراءة والمقارنة : المراجعة
  2027-01 : الصقل
  2027-02 : سطح المكتب
```

## الأرباع

```mermaid
quadrantChart
  title Priority of the next steps
  x-axis Low effort --> High effort
  y-axis Low value --> High value
  quadrant-1 Plan
  quadrant-2 Do now
  quadrant-3 Later
  quadrant-4 Maybe
  Background updates: [0.7, 0.8]
  VS Code fixes: [0.4, 0.5]
  Samples: [0.2, 0.6]
```

## المتطلبات

```mermaid
requirementDiagram
  requirement rtl_reading {
    id: 1
    text: every block reads in its own direction
    risk: low
    verifymethod: test
  }
  element viewer {
    type: module
  }
  viewer - satisfies -> rtl_reading
```

## C4

```mermaid
C4Context
  title Docs Reader
  Person(user, "Reader")
  System(app, "Docs Reader", "Android and desktop")
  System_Ext(github, "GitHub")
  Rel(user, app, "Reads, compares, comments")
  Rel(app, github, "Clones, sends comments")
```

## سانكي

```mermaid
sankey-beta
  Phone,Viewer,60
  Desktop,Viewer,40
  Viewer,Markdown,70
  Viewer,Code,30
```

## الرسم البياني

```mermaid
xychart-beta
  title "Core tests per step"
  x-axis [P4.9, P4.4, P4.3, P4.10, P4.11]
  y-axis "Tests" 100 --> 140
  bar [124, 125, 125, 131, 132]
  line [124, 125, 125, 131, 132]
```

## الكتل

```mermaid
block-beta
  columns 3
  app["التطبيق"] core["النواة"] web["العارض"]
```

## الحزمة

```mermaid
packet-beta
  0-15: "Source Port"
  16-31: "Destination Port"
  32-63: "Sequence Number"
```

## كانبان

```mermaid
kanban
  todo[للعمل]
    t1[التحديث في الخلفية]
  doing[قيد العمل]
    t2[ملفات التجربة]
  done[انتهى]
    t3[البحث داخل الملف]
```

## الرادار

```mermaid
---
config:
  radar:
    marginLeft: 90
    marginRight: 90
---
radar-beta
  axis Reading, Comparing, Commenting, Searching
  curve app{5, 4, 4, 5}
```

## الخريطة الشجرية

```mermaid
treemap-beta
"المشروع"
    "app": 40
    "core": 35
    "web": 25
```

## لا تُرسم عمداً

الخريطة الذهنية ومخطط المعمارية ليسا في نسخة Mermaid المضمّنة، فيبقى نصهما مع سطر الخطأ (هذا مقصود):

```mermaid
mindmap
  root((العارض))
    المعادلات
    المخططات
```

```mermaid
architecture-beta
  service db(database)[Database]
```

ومخطط مكسور عمداً: سهم بلا نهاية.

```mermaid
graph LR
  A -->
```
