<!-- viewer-check: katex-errors=0 mermaid-errors=0 -->
# الشيفرة

كتل الشيفرة تُعرض من اليسار إلى اليمين بتلوين لغتها، والتعليقات والنصوص العربية داخلها بترتيب صحيح.
جرّب إعداد *التفاف أسطر الشيفرة الطويلة*.

## Kotlin

```kotlin
// يفتح المستودع ويقرأ الملف عند نسخة معيّنة
fun read(repo: GitRepo, rev: String, path: String): String? {
    val text = repo.readText(rev, path) ?: return null
    println("قُرئ $path: ${text.length} حرفاً")
    return text
}
```

## TypeScript

```ts
/** يبحث داخل المستند ويعلّم التطابقات. */
export function find(query: string, options: FindOptions = {}): number {
  const matcher = createMatcher(query, options); // المطابِق نفسه في النواة
  return matcher.findAll(document.body.textContent ?? '').length;
}
```

## Python

```python
def greet(name: str) -> str:
    # تحية بالعربية
    return f"مرحباً يا {name}!"

print(greet("العالم"))
```

## Bash

```bash
#!/usr/bin/env bash
set -euo pipefail
cd web && npm test   # اختبارات العارض
./gradlew :core:test --offline
```

## JSON وYAML

```json
{
  "name": "docs-rtl-reader-web",
  "description": "عارض Markdown من اليمين إلى اليسار",
  "dependencies": { "katex": "^0.19.1" }
}
```

```yaml
name: build
on: [push]
jobs:
  test:
    runs-on: ubuntu-latest   # الخادم
    steps:
      - run: ./gradlew :core:test
```

## SQL وHTML وCSS

```sql
SELECT name, COUNT(*) AS files
FROM repositories
WHERE branch = 'main' -- الفرع الرئيسي
GROUP BY name;
```

```html
<p dir="rtl">فقرة <strong>عربية</strong> في HTML</p>
```

```css
.markdown-body table.tw-fit th { padding-left: 8px; } /* حشو أصغر */
```

## Diff

```diff
- val old = "قديم"
+ val new = "جديد"
  val same = true
```

## Java وGo وRust وC#

```java
public class Hello { public static void main(String[] a) { System.out.println("مرحبا"); } }
```

```go
package main

import "fmt"

func main() { fmt.Println("مرحبا") }
```

```rust
fn main() { println!("مرحبا {}", 42); }
```

```csharp
Console.WriteLine("مرحبا");
```

## سطر طويل جداً

```kotlin
val veryLongLine = listOf("first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "ninth", "tenth", "eleventh", "twelfth") // تعليق في آخر سطر طويل
```

## بلا لغة، ولغة غير معروفة، وكتلة بمسافات

```
نص عادي بلا تلوين
plain text without highlighting
```

```notalanguage
some code in a language that is not known
```

    كتلة شيفرة بأربع مسافات في أول كل سطر
    indented code block
