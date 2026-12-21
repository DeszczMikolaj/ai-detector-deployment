@import detector.admin.web.ui.LayoutContext
@import detector.admin.web.audit.AuditView
@import static detector.admin.web.ui.Formats.*
@param LayoutContext layout
@param AuditView audit
<section id="audit" class="grid gap-6" aria-labelledby="audit-filter-title"
         hx-target="#audit" hx-swap="outerHTML" hx-push-url="true">
    <form class="panel grid gap-4 sm:grid-cols-2 xl:grid-cols-4" method="get" action="/admin/audit" hx-get="/admin/audit"
          role="search" aria-labelledby="audit-filter-title">
        <h2 class="section-title col-span-full" id="audit-filter-title">${layout.t("audit.filter.title")}</h2>
        @for(var f : new String[] {"actor", "action", "from", "to"})
        !{var value = switch (f) { case "actor" -> audit.actor(); case "action" -> audit.action(); case "from" -> audit.from(); default -> audit.to(); };}
        !{var error = audit.error(f);}
        <div class="field">
            <label class="field__label" for="audit-${f}">${layout.t("audit.filter." + f)}</label>
            <input class="field__input" id="audit-${f}" name="${f}" value="${value}"
                   type="${f.equals("from") || f.equals("to") ? "date" : "text"}" maxlength="100" autocomplete="off"
                   aria-invalid="${error != null ? "true" : null}"
                   aria-describedby="${error != null ? "audit-" + f + "-error" : null}">
            @if(error != null)
            <p class="field__error" id="audit-${f}-error"><span aria-hidden="true">✗ </span>${error}</p>
            @endif
        </div>
        @endfor
        <div class="col-span-full flex flex-wrap gap-2">
            <button class="btn" type="submit">${layout.t("audit.filter.submit")}</button>
            <a class="btn btn--secondary" href="/admin/audit" hx-get="/admin/audit">${layout.t("audit.filter.clear")}</a>
        </div>
    </form>

    <div class="panel" role="region" aria-label="${layout.t("audit.title")}" aria-live="polite" tabindex="0">
        @if(audit.error("page") != null)
        <p class="field__error"><span aria-hidden="true">✗ </span>${audit.error("page")}</p>
        @endif
        @if(audit.page() == null)
        <p class="text-help">${layout.t("audit.fixFilter")}</p>
        @elseif(audit.page().items().isEmpty())
        <p class="text-help">${layout.t("audit.none")}</p>
        @else
        !{var p = audit.page();}
        <table class="table">
            <caption>${layout.t("audit.caption", integer(p.total()), p.page() + 1, p.totalPages())}</caption>
            <thead>
            <tr>
                <th scope="col">${layout.t("audit.col.at")}</th>
                <th scope="col">${layout.t("audit.col.actor")}</th>
                <th scope="col">${layout.t("audit.col.action")}</th>
                <th scope="col">${layout.t("audit.col.target")}</th>
                <th scope="col">${layout.t("audit.col.details")}</th>
            </tr>
            </thead>
            <tbody>
            @for(var e : p.items())
            <tr>
                <td><time datetime="${isoDateTime(e.at())}">${dateTime(e.at())}</time></td>
                <td>${e.actor()}</td>
                <td><code>${e.action()}</code></td>
                <td>@if(e.target() != null)<code>${e.target()}</code>@else—@endif</td>
                <td>@if(e.details() != null)${e.details()}@else—@endif</td>
            </tr>
            @endfor
            </tbody>
        </table>
        @endif
        @if(audit.previousHref() != null || audit.nextHref() != null)
        <nav class="mt-4 flex gap-4" aria-label="${layout.t("audit.pages")}">
            @if(audit.previousHref() != null)
            <a href="${audit.previousHref()}" hx-get="${audit.previousHref()}" rel="prev">${layout.t("audit.previous")}</a>
            @endif
            @if(audit.nextHref() != null)
            <a href="${audit.nextHref()}" hx-get="${audit.nextHref()}" rel="next">${layout.t("audit.next")}</a>
            @endif
        </nav>
        @endif
    </div>
</section>
