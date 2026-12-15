// جسر سطح المكتب: العارض يرسل رسائله إلى window.Bridge.postMessage كما في أندرويد، وهنا تُمرَّر إلى
// التطبيق عبر cefQuery التي تضعها JCEF في الصفحة. لا يتغيّر العارض نفسه (ADR-0007، القاعدة 4).
window.Bridge = {
  postMessage: function (json) {
    // JCEF تنقل النص إلى Java بترميز JNI (UTF-8 المعدَّل)، فتُقطع الرسالة عند أول محرف خارج المستوى الأساسي
    // (رمز تعبيري مثل 🔄 في صفحة مصدَّرة). الرسالة JSON والمحرف لا يكون إلا داخل نص، فكل نصف من زوجه
    // يُكتب \uXXXX، ويقرؤه Java كما هو.
    var safe = json.replace(/[\ud800-\udfff]/g, function (c) { return '\\u' + c.charCodeAt(0).toString(16); });
    if (window.cefQuery) window.cefQuery({ request: safe, persistent: false, onSuccess: function () {}, onFailure: function () {} });
  },
};
