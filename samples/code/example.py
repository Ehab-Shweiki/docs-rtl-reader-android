"""ملف Python للعرض بعرض الشيفرة."""

from dataclasses import dataclass


@dataclass
class Book:
    title: str
    pages: int


def total_pages(books: list[Book]) -> int:
    # مجموع الصفحات
    return sum(b.pages for b in books)


if __name__ == "__main__":
    books = [Book("الكتاب الأول", 120), Book("The second book", 340)]
    print(f"المجموع: {total_pages(books)} صفحة")
