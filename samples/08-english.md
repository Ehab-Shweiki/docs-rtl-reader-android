<!-- viewer-check: katex-errors=0 mermaid-errors=0 -->
# An English document

This file is mostly English, so the whole page reads left to right without any setting. A paragraph
that is mostly Arabic still reads right to left on its own:

هذه فقرة عربية داخل مستند إنجليزي، فتُعرض من اليمين إلى اليسار وحدها.

## Lists and quotes

- An English item
- بند عربي في قائمة إنجليزية
- A mixed item with «كلمة عربية» inside

> A quote in English.

> اقتباس عربي في مستند إنجليزي.

## A formula and a diagram

The area of a circle is $A = \pi r^2$.

```mermaid
flowchart LR
  Read --> Compare --> Comment
```

## Code

```kotlin
val greeting = "Hello" // English comment
```
