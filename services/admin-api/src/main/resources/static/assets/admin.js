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

  // After a swap, focus where the user should continue: the first invalid field of a form swapped back with errors
  // (422/409), else a loaded panel's [data-autofocus] heading (sample drawer: no announcement of its whole text),
  // else the form's alert.
  document.addEventListener("htmx:afterSwap", function (event) {
    // outerHTML replaces the target element: look the new one up by id.
    var id = event.detail.target && event.detail.target.id;
    var root = id ? document.getElementById(id) : null;
    if (!root) {
      return;
    }
    var target = root.querySelector('[aria-invalid="true"]') || root.querySelector("[data-autofocus]");
    if (!target && root.tagName === "FORM") {
      target = root.querySelector('[role="alert"]');
      if (target && !target.hasAttribute("tabindex")) {
        target.setAttribute("tabindex", "-1");
      }
    }
    if (target) {
      target.focus();
    }
  });

  // An error toast (403, 404, 500) is outside a modal dialog, so it would be inert behind it. Close the dialog the
  // failed command came from; polling in the background does not touch a dialog that is open.
  document.addEventListener("htmx:afterSwap", function (event) {
    var config = event.detail.requestConfig;
    var dialog = config && config.elt && config.elt.closest("dialog");
    if (dialog && event.detail.target && event.detail.target.id === "toasts") {
      dialog.close();
    }
  });

  document.addEventListener("click", function (event) {
    var opener = event.target.closest("[data-dialog-open]");
    if (opener) {
      var dialog = document.getElementById(opener.getAttribute("data-dialog-open"));
      if (dialog && typeof dialog.showModal === "function") {
        // The opener is a link to the no-JS confirmation page; with a dialog available, stay on this page.
        event.preventDefault();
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
