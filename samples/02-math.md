<!-- viewer-check: katex-errors=1 mermaid-errors=0 -->
# المعادلات

تُرسم المعادلات بـ KaTeX من ملفات التطبيق نفسه (بلا شبكة)، من اليسار إلى اليمين حتى داخل السطر العربي.
ويُختار كل منها للتعليق كتلةً كاملة بسطورها.

## داخل السطر

الطاقة $E = mc^2$ في سطر عربي، والكسر $\frac{a}{b}$ في وسط الجملة، والجذر $\sqrt{x^2 + y^2}$ بعده.

The same in English: Euler's identity $e^{i\pi} + 1 = 0$ and the golden ratio $\varphi = \frac{1 + \sqrt{5}}{2}$.

الصيغة الثانية بعلامات `` ` `` تسمح بما يشبه الشيفرة: $`a < b \land b < c`$.

## ليست معادلات

المبالغ تبقى نصاً: سعره $5 وسعر الآخر $10، وكذلك $ 20 بمسافة، و\$30 بشرطة مائلة عكسية.

## في سطورها

$$
\int_0^1 x^2 \, dx = \frac{1}{3}
$$

$$\sum_{k=1}^{n} k = \frac{n(n+1)}{2}$$

```math
\lim_{x \to 0} \frac{\sin x}{x} = 1
```

## الحروف والرموز

$$
\alpha, \beta, \gamma, \Delta, \Omega, \pi, \theta, \lambda, \mu, \sigma \quad
\mathbb{R}, \mathbb{N}, \mathbb{Z}, \mathbb{Q}, \mathbb{C} \quad
\forall x \in A, \exists y \notin B, A \subseteq B, A \cup B, A \cap B, \emptyset
$$

$$
\vec{v}, \hat{x}, \bar{y}, \tilde{z}, \dot{a}, \ddot{b} \quad
\leq, \geq, \neq, \approx, \equiv, \propto, \infty, \partial, \nabla
$$

## الكسور والجذور والأُسس

$$
\frac{\frac{1}{x} + \frac{1}{y}}{x + y} = \frac{1}{xy}, \qquad
\sqrt[3]{27} = 3, \qquad
x^{y^{z}} \neq (x^y)^z, \qquad
\binom{n}{k} = \frac{n!}{k!\,(n-k)!}
$$

## المجاميع والتكاملات والنهايات

$$
\sum_{i=0}^{\infty} \frac{1}{2^i} = 2, \qquad
\prod_{p \text{ prime}} \frac{1}{1 - p^{-s}} = \zeta(s), \qquad
\oint_C \vec{F} \cdot d\vec{r} = \iint_S (\nabla \times \vec{F}) \cdot d\vec{S}
$$

## المصفوفات

$$
A = \begin{pmatrix} 1 & 2 & 3 \\ 4 & 5 & 6 \\ 7 & 8 & 9 \end{pmatrix}, \quad
B = \begin{bmatrix} a & b \\ c & d \end{bmatrix}, \quad
\det B = \begin{vmatrix} a & b \\ c & d \end{vmatrix} = ad - bc
$$

## الحالات

$$
|x| = \begin{cases} x & \text{if } x \geq 0 \\ -x & \text{if } x < 0 \end{cases}
$$

## المحاذاة على أكثر من سطر

$$
\begin{aligned}
(a + b)^2 &= (a + b)(a + b) \\
          &= a^2 + ab + ba + b^2 \\
          &= a^2 + 2ab + b^2
\end{aligned}
$$

## الأقواس والتسميات والألوان

$$
\left( \frac{a}{b} \right)^2, \quad
\underbrace{1 + 2 + \cdots + n}_{n \text{ terms}}, \quad
\overbrace{x + y}^{\text{sum}}, \quad
\boxed{E = mc^2}, \quad
{\color{red} x} + {\color{blue} y}
$$

$$
f(x) = x^2 \tag{1}
$$

## معادلة طويلة (تُمرَّر أفقياً وحدها على الهاتف)

$$
f(x) = a_0 + a_1 x + a_2 x^2 + a_3 x^3 + a_4 x^4 + a_5 x^5 + a_6 x^6 + a_7 x^7 + a_8 x^8 + a_9 x^9 + a_{10} x^{10} + a_{11} x^{11} + a_{12} x^{12}
$$

## في القوائم والاقتباسات والجداول

- قانون نيوتن الثاني: $F = ma$
- السرعة: $v = \frac{d}{t}$
  $$
  v_{avg} = \frac{\Delta x}{\Delta t}
  $$

> معادلة في اقتباس: $a^2 + b^2 = c^2$ (فيثاغورس).

| القانون | الصيغة |
| --- | --- |
| فيثاغورس | $a^2 + b^2 = c^2$ |
| مساحة الدائرة | $A = \pi r^2$ |
| المعادلة التربيعية | $x = \frac{-b \pm \sqrt{b^2 - 4ac}}{2a}$ |

## معادلة خاطئة عمداً

أمر غير معروف يظهر اسمه بالأحمر وتُرسم بقية المعادلة:

$$
\frac{1}{2} + \unknowncommand{x}
$$

ومعادلة ناقصة (قوس لم يُغلق) لا تُرسم، فيظهر نصها بالأحمر وسبب الخطأ عند الوقوف عليها (هذا مقصود):

$$
\frac{1}{2
$$
