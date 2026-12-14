// Admin panel glue (P05). No inline scripts: CSP has script-src 'self'.
// - CSRF header for htmx requests from <meta name="_csrf_header"> / <meta name="_csrf"> (Spring Security, M08).
// - Session expiry: the server answers htmx requests with 401 + "HX-Refresh: true"; reloading here is the fallback.
// - <dialog>: [data-dialog-open="id"] opens a modal dialog, [data-dialog-close] closes the enclosing one.
(function () {
  "use strict";

  function meta(name) {
    var element = document.querySelector('meta[name="' + name + '"]');
    return element ? element.getAttribute("content") : null;
  }

  document.addEventListener("htmx:configRequest", function (event) {
    var header = meta("_csrf_header");
    var token = meta("_csrf");
    if (header && token) {
      event.detail.headers[header] = token;
    }
  });

  document.addEventListener("htmx:responseError", function (event) {
    if (event.detail.xhr && event.detail.xhr.status === 401) {
      window.location.reload();
    }
  });

  document.addEventListener("click", function (event) {
    var opener = event.target.closest("[data-dialog-open]");
    if (opener) {
      var dialog = document.getElementById(opener.getAttribute("data-dialog-open"));
      if (dialog && typeof dialog.showModal === "function") {
        dialog.showModal();
      }
      return;
    }
    var closer = event.target.closest("[data-dialog-close]");
    if (closer) {
      var parent = closer.closest("dialog");
      if (parent) {
        parent.close();
      }
    }
  });
})();
