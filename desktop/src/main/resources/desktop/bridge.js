// جسر سطح المكتب: العارض يرسل رسائله إلى window.Bridge.postMessage كما في أندرويد، وهنا تُمرَّر إلى
// التطبيق عبر cefQuery التي تضعها JCEF في الصفحة. لا يتغيّر العارض نفسه (ADR-0007، القاعدة 4).
window.Bridge = {
  postMessage: function (json) {
    if (window.cefQuery) window.cefQuery({ request: json, persistent: false, onSuccess: function () {}, onFailure: function () {} });
  },
};
