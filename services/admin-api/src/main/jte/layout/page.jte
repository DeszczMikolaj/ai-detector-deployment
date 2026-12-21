@import detector.admin.web.ui.LayoutContext
@import gg.jte.Content
@param LayoutContext layout
@param String title
@param Content content
<!DOCTYPE html>
<html lang="pl">
<head>
@template.layout.head(layout = layout, title = title)
</head>
<body>
<a class="sr-only focus:not-sr-only focus:absolute focus:left-4 focus:top-4 focus:bg-paper-0 focus:p-2" href="#main">${layout.t("layout.skip")}</a>
<header class="flex flex-wrap items-center gap-4 border-b border-line-1 px-6 py-3">
    <p class="micro-label">${layout.t("app.name")}</p>
    <span class="badge badge--env" title="${layout.t("layout.environment")}">${layout.environmentLabel()}</span>
    <nav class="ml-auto" aria-label="${layout.t("nav.label")}">
        <ul class="flex flex-wrap gap-x-4 gap-y-2 font-ui text-sm">
            @for(var item : layout.nav())
            <li><a href="${item.href()}" aria-current="${item.current() ? "page" : null}">${item.label()}</a></li>
            @endfor
        </ul>
    </nav>
    @if(layout.csrf().isPresent())
    <%-- Wylogowanie (S7): zwykły formularz POST z tokenem CSRF, działa bez JavaScriptu (M08: POST /logout). --%>
    <form method="post" action="/logout">
        <input type="hidden" name="${layout.csrf().get().parameterName()}" value="${layout.csrf().get().token()}">
        <button class="btn btn--secondary" type="submit">${layout.t("layout.logout")}</button>
    </form>
    @endif
</header>
<main id="main" class="mx-auto grid max-w-[80rem] gap-6 px-6 py-6">
${content}
</main>
<div id="toasts" class="toast-region" role="status" aria-live="polite"></div>
</body>
</html>
