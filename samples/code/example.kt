package samples

// ملف Kotlin للعرض بعرض الشيفرة: أرقام الأسطر، والتلوين، والتعليقات العربية
data class Book(val title: String, val pages: Int)

/** يرتّب الكتب بعدد صفحاتها، الأطول أولاً. */
fun longestFirst(books: List<Book>): List<Book> =
    books.sortedByDescending { it.pages }

fun main() {
    val books = listOf(
        Book("الكتاب الأول", 120),
        Book("The second book", 340),
        Book("الْكِتَابُ الثالث", 90),
    )
    for (b in longestFirst(books)) {
        println("${b.title}: ${b.pages} صفحة") // يطبع العنوان وعدد الصفحات
    }
}
