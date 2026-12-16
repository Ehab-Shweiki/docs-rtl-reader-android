<!-- viewer-check: katex-errors=0 mermaid-errors=0 -->
# مخططات Mermaid الأخرى

في [`03-diagrams.md`](03-diagrams.md) عشرون نوعاً تكفيها نسخة Mermaid المصغّرة، وهي التي تُحمَّل لأغلب
الملفات. وهذا الملف فيه بقية الأنواع، وما يحتاج النسخة الكاملة:

- **الخريطة الذهنية، ومخطط المعمارية، وتخطيط ELK، والمعادلة داخل المخطط** ليست في النسخة المصغّرة.
  فيُحمِّل العارض النسخة الكاملة من ملفاته (لا من الشبكة)، ولا يحمّلها إلا لملف فيه أحدها، كهذا الملف.
  في سطح المكتب والهاتف يتأخر أول رسم قليلاً لذلك.
- **الأنواع الأحدث** في Mermaid 12: فن، وعظمة السمكة، وشجرة الملفات، ووردلي، وكنفين، وسكك القواعد،
  وحالات الاستخدام، والمسارات، ونمذجة الأحداث، وتدفق الوكلاء. أكثرها «تجريبي» (`-beta`) في Mermaid
  نفسه، فقد تتغير صيغتها في إصدار لاحق.

كل المخططات هنا ينبغي أن تُرسم، ولا خطأ مقصوداً فيها. وأسماء بعض العناصر لاتينية لأن صيغة النوع لا
تقبل غيرها في المعرّفات، والنص الظاهر عربي حيث تقبله.

| النوع | الكلمة الأولى | أين |
| --- | --- | --- |
| انسيابي، تسلسل، أصناف، حالات، كيانات، جانت، دائري، رحلة، Git، خط زمني، أرباع، متطلبات، C4، سانكي، XY، كتل، حزمة، كانبان، رادار، خريطة شجرية | `flowchart` … `treemap-beta` | [03-diagrams.md](03-diagrams.md) |
| الخريطة الذهنية | `mindmap` | [هنا](#الخريطة-الذهنية) |
| المعمارية | `architecture-beta` | [هنا](#المعمارية) |
| تخطيط ELK | `layout: elk` | [هنا](#تخطيط-elk) |
| معادلة في مخطط | `$$…$$` | [هنا](#معادلة-داخل-المخطط) |
| فن | `venn-beta` | [هنا](#فن) |
| عظمة السمكة | `ishikawa-beta` | [هنا](#عظمة-السمكة) |
| شجرة الملفات | `treeView-beta` | [هنا](#شجرة-الملفات) |
| وردلي | `wardley-beta` | [هنا](#وردلي) |
| كنفين | `cynefin-beta` | [هنا](#كنفين) |
| سكك القواعد | `railroad-beta` وأخواتها | [هنا](#سكك-القواعد) |
| حالات الاستخدام | `usecase-beta` | [هنا](#حالات-الاستخدام) |
| المسارات | `swimlane-beta` | [هنا](#المسارات) |
| نمذجة الأحداث | `eventmodeling` | [هنا](#نمذجة-الأحداث) |
| تدفق الوكلاء | `agentflow-beta` | [هنا](#تدفق-الوكلاء) |
| المظهر المرسوم باليد، والسمة في الترويسة | `look: handDrawn` | [هنا](#المظهر-والسمة) |

ولا يرسم العارض `zenuml`: ليس في Mermaid نفسه، بل إضافة منفصلة.

## الخريطة الذهنية

```mermaid
mindmap
  root((العارض))
    المعادلات
      KaTeX
      داخل السطر
      في سطورها
    المخططات
      Mermaid المصغّرة
      Mermaid الكاملة
        عند الحاجة فقط
    المقارنة
      في السطر
      تحت السطر
      جنباً إلى جنب
    الملاحظات
```

## المعمارية

```mermaid
architecture-beta
  group phone(cloud)[الهاتف]
  service app(server)[التطبيق] in phone
  service repo(disk)[المستودع على الجهاز] in phone
  service gh(internet)[GitHub]
  service db(database)[الإعدادات] in phone

  app:R -- L:repo
  repo:R -- L:gh
  app:B -- T:db
```

## تخطيط ELK

التخطيط نفسه يختاره سطر في ترويسة المخطط. ELK يرتّب المخطط الكثير الأسهم بتقاطعات أقل:

```mermaid
---
config:
  layout: elk
---
flowchart LR
  A[فتح ملف] --> B{Markdown؟}
  B -- نعم --> C[العرض المنسّق]
  B -- لا --> D[عرض الشيفرة]
  C --> E[المعادلات]
  C --> F[المخططات]
  C --> G[الجداول]
  D --> H[التلوين]
  E & F & G & H --> I[الصفحة]
```

## معادلة داخل المخطط

النص بين `$$` في تسمية عقدة أو سهم يُرسم معادلةً:

```mermaid
flowchart LR
  A["$$x = \frac{-b \pm \sqrt{b^2 - 4ac}}{2a}$$"] -->|"$$\Delta = b^2 - 4ac$$"| B["الجذران"]
  B --> C["$$\Delta \lt 0$$"]
  C --> D["لا حل حقيقي"]
```

## فن

```mermaid
venn-beta
  set A["القراءة"]
  set B["المقارنة"]
  set C["التعليق"]
  union A,B["ملف وتاريخه"]
  union B,C["مراجعة"]
```

## عظمة السمكة

```mermaid
ishikawa-beta
  تأخر المراجعة
    الناس
      انشغال المراجع
      نقص الشرح
    الأدوات
      بطء البناء
      مقارنة صعبة القراءة
    الطريقة
      تغييرات كبيرة دفعة واحدة
```

## شجرة الملفات

```mermaid
treeView-beta
  "docs-rtl-reader-android"
    "app"
      "src"
        "main"
    "core"
    "desktop"
    "web"
      "src"
        "viewer"
          "rich.ts"
    "samples"
      "12-mermaid.md"
```

## وردلي

خريطة وردلي: الأعلى أقرب إلى المستخدم، والأيمن أكثر نضجاً.

```mermaid
wardley-beta
  title سلسلة القيمة في العارض
  anchor "القارئ" [0.95, 0.30]
  component "قراءة الملفات" [0.85, 0.45]
  component "العرض المنسّق" [0.70, 0.55]
  component "المخططات" [0.50, 0.65]
  component "Mermaid" [0.30, 0.80]
  component "Git" [0.20, 0.90]
  "القارئ" -> "قراءة الملفات"
  "قراءة الملفات" -> "العرض المنسّق"
  "قراءة الملفات" -> "Git"
  "العرض المنسّق" -> "المخططات"
  "المخططات" -> "Mermaid"
```

## كنفين

أسماء المجالات الخمسة إنجليزية في الصيغة، وما فيها عربي:

```mermaid
cynefin-beta
  title أين يقع القرار؟
  clear
    "إضافة نوع مخطط معروف"
  complicated
    "اختيار مكتبة الرسوم"
  complex
    "شكل المقارنة الأوضح للقارئ"
  chaotic
    "عطل يمنع فتح الملفات"
  confusion
    "طلب لم يتضح بعد"
  complex --> complicated : "بعد التجربة"
```

## سكك القواعد

أربع صيغ لكتابة القواعد نفسها، تُرسم «سككاً» تتبعها العين. صيغة Mermaid:

```mermaid
railroad-beta
  title رقم
  number = sequence(optional(terminal("-")), oneOrMore(nonterminal("digit")), optional(sequence(terminal("."), oneOrMore(nonterminal("digit")))));
  digit = choice(terminal("0"), terminal("1"), terminal("9"));
```

وEBNF:

```mermaid
railroad-ebnf-beta
  number = ["-"], digit, {digit}, [".", digit, {digit}];
  digit = "0" | "1" | "9";
```

وABNF:

```mermaid
railroad-abnf-beta
  number = ["-"] 1*digit ["." 1*digit];
  digit = %x30-39;
```

وPEG:

```mermaid
railroad-peg-beta
  number <- "-"? digit+ ("." digit+)?;
  digit <- "0" / "1" / "9";
```

## حالات الاستخدام

```mermaid
usecase-beta
  actor reader(القارئ)
  actor reviewer(المراجع)
  systemBoundary app[التطبيق]
    open(فتح ملف)
    compare(مقارنة نسختين)
    comment(كتابة تعليق)
  end
  reader --> open
  reader --> compare
  reviewer --> comment
```

## المسارات

مخطط انسيابي مقسوم مسارات، كل مسار لجهة:

```mermaid
swimlane-beta LR
  subgraph phone[الهاتف]
    A[يفتح الملف] --> B[يطلب العرض]
  end
  subgraph viewer[العارض]
    C[يرسم المستند] --> D{فيه مخطط؟}
    D -- نعم --> E[يحمّل Mermaid]
  end
  subgraph gh[GitHub]
    F[يُرسل التعليق]
  end
  B --> C
  E --> F
```

## نمذجة الأحداث

فتح ملف ورسم مخططاته. المعرّفات هنا لاتينية: الصيغة لا تقبل غيرها.

```mermaid
eventmodeling
  tf 01 ui FileScreen
  tf 02 cmd OpenFile
  tf 03 evt FileOpened
  tf 04 rmo RenderedPage ->> 03
  tf 05 pcr DiagramLoader ->> 04
  tf 06 evt DiagramsDrawn
```

## تدفق الوكلاء

```mermaid
agentflow-beta LR
  U[المستخدم] --> A[الوكيل]
  A --> T[(الأدوات)]
  A --> M[(الذاكرة)]
  T --> A
  A --> R[الرد]
```

## المظهر والسمة

ترويسة المخطط تختار مظهراً مرسوماً باليد وسمة أخرى:

```mermaid
---
config:
  look: handDrawn
  theme: forest
---
flowchart LR
  A[مسودة] --> B[مراجعة] --> C[نشر]
```
