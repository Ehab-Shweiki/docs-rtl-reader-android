// ملف TypeScript للعرض بعرض الشيفرة
export interface Book {
  title: string;
  pages: number;
}

/** الكتب التي في عنوانها كلمة، دون اعتبار حالة الأحرف. */
export function withWord(books: Book[], word: string): Book[] {
  const w = word.toLowerCase();
  return books.filter((b) => b.title.toLowerCase().includes(w));
}

const books: Book[] = [
  { title: 'الكتاب الأول', pages: 120 },
  { title: 'The Second Book', pages: 340 },
];
console.log(withWord(books, 'book')); // [{ title: 'The Second Book', ... }]
