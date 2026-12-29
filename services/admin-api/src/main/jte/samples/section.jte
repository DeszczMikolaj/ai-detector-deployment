@import detector.admin.web.ui.LayoutContext
@import detector.admin.web.ui.Badges
@import detector.admin.web.samples.SamplesView
@import detector.admin.application.view.SampleStatus
@import detector.admin.application.view.SampleType
@import detector.admin.application.view.RejectionReason
@import static detector.admin.web.ui.Formats.*
@param LayoutContext layout
@param SamplesView samples
<section id="samples" class="grid content-start gap-6" aria-labelledby="samples-filter-title"
         hx-target="#samples" hx-swap="outerHTML"
         hx-get="/admin/samples${samples.page() != null && samples.page().page() > 0 ? "?page=" + samples.page().page() : ""}" hx-trigger="samples-changed from:body" hx-include="#samples-filter"
         hx-disinherit="hx-include">
    <form id="samples-filter" class="panel grid gap-4 sm:grid-cols-2 xl:grid-cols-4" method="get" action="/admin/samples"
          hx-get="/admin/samples" hx-push-url="true" role="search" aria-labelledby="samples-filter-title">
        <h2 class="section-title col-span-full" id="samples-filter-title">${layout.t("samples.filter.title")}</h2>
        <div class="field">
            <label class="field__label" for="samples-status">${layout.t("samples.filter.status")}</label>
            <select class="field__input" id="samples-status" name="status"
                    aria-invalid="${samples.error("status") != null ? "true" : null}">
                <option value="">${layout.t("samples.filter.any")}</option>
                @for(var s : SampleStatus.values())
                <option value="${s.name()}" selected="${s.name().equals(samples.status())}">${layout.t("sample.status." + s.name())}</option>
                @endfor
            </select>
        </div>
        <div class="field">
            <label class="field__label" for="samples-type">${layout.t("samples.filter.type")}</label>
            <select class="field__input" id="samples-type" name="type"
                    aria-invalid="${samples.error("type") != null ? "true" : null}">
                <option value="">${layout.t("samples.filter.any")}</option>
                @for(var t : SampleType.values())
                <option value="${t.name()}" selected="${t.name().equals(samples.type())}">${layout.t("sample.type." + t.name())}</option>
                @endfor
            </select>
        </div>
        <div class="field">
            <label class="field__label" for="samples-domain">${layout.t("samples.filter.domain")}</label>
            <input class="field__input" id="samples-domain" name="domain" value="${samples.domain()}" maxlength="50"
                   autocomplete="off" spellcheck="false"
                   aria-invalid="${samples.error("domain") != null ? "true" : null}"
                   aria-describedby="${samples.error("domain") != null ? "samples-domain-error" : null}">
            @if(samples.error("domain") != null)
            <p class="field__error" id="samples-domain-error"><span aria-hidden="true">✗ </span>${samples.error("domain")}</p>
            @endif
        </div>
        <div class="field">
            <label class="field__label" for="samples-sort">${layout.t("samples.filter.sort")}</label>
            <select class="field__input" id="samples-sort" name="sort">
                @for(var key : SamplesView.SORT_KEYS)
                <option value="${key}" selected="${key.equals(samples.sort())}">${layout.t("samples.sort." + key)}</option>
                @endfor
            </select>
        </div>
        <div class="col-span-full flex flex-wrap gap-2">
            <button class="btn" type="submit">${layout.t("audit.filter.submit")}</button>
            <a class="btn btn--secondary" href="/admin/samples" hx-get="/admin/samples" hx-push-url="true">${layout.t("audit.filter.clear")}</a>
        </div>
    </form>

    @if(samples.bulkMessage() != null)
    <p class="toast ${samples.bulk() != null && samples.bulk().failed().isEmpty() ? "toast--ok" : "toast--warn"}" role="status">
        <span class="toast__symbol" aria-hidden="true">${samples.bulk() != null && samples.bulk().failed().isEmpty() ? "✓" : "⚠"}</span>${samples.bulkMessage()}
    </p>
    @if(samples.bulk() != null && !samples.bulk().failed().isEmpty())
    <ul class="text-sm">
        @for(var x : samples.bulk().failed())
        <li><a href="/admin/samples/${x.id()}">#${x.id()}</a>: ${layout.t("samples.bulk.failure." + x.code())}</li>
        @endfor
    </ul>
    @endif
    @endif

    <div class="panel grid grid-cols-1 gap-4">
        @if(samples.page() == null)
        @for(var e : samples.errors().entrySet())
        @if(!e.getKey().equals("domain"))
        <p class="field__error"><span aria-hidden="true">✗ </span>${e.getValue()}</p>
        @endif
        @endfor
        <p class="text-help">${layout.t("audit.fixFilter")}</p>
        @elseif(samples.page().items().isEmpty())
        <p class="text-help">${layout.t("samples.none")}</p>
        @else
        !{var p = samples.page();}
        !{var f = samples.bulkForm();}
        <form id="samples-bulk" class="grid grid-cols-1 gap-4" method="post" action="/admin/samples/bulk" hx-post="/admin/samples/bulk"
              hx-disabled-elt="find button[type=submit]">
            @if(layout.csrf().isPresent())
            <input type="hidden" name="${layout.csrf().get().parameterName()}" value="${layout.csrf().get().token()}">
            @endif
            <input type="hidden" name="status" value="${samples.status()}">
            <input type="hidden" name="type" value="${samples.type()}">
            <input type="hidden" name="domain" value="${samples.domain()}">
            <input type="hidden" name="sort" value="${samples.sort()}">
            <input type="hidden" name="page" value="${p.page()}">
            <table class="table">
                <caption>${layout.t("samples.caption", integer(p.total()), p.page() + 1, p.totalPages())}</caption>
                <thead>
                <tr>
                    <th scope="col"><span class="sr-only">${layout.t("samples.col.select")}</span></th>
                    <th scope="col">${layout.t("samples.col.id")}</th>
                    <th scope="col">${layout.t("samples.col.status")}</th>
                    <th scope="col">${layout.t("samples.col.checks")}</th>
                    <th scope="col">${layout.t("samples.col.domain")}</th>
                    <th scope="col" class="table__num">${layout.t("samples.col.tokens")}</th>
                    <th scope="col">${layout.t("samples.col.created")}</th>
                </tr>
                </thead>
                <tbody>
                @for(var s : p.items())
                <tr>
                    <td>
                        @if(s.status() == SampleStatus.PENDING)
                        <input type="checkbox" name="ids" value="${s.id()}" id="sample-select-${s.id()}"
                               checked="${f.selected(s.id())}"
                               aria-label="${layout.t("samples.select", s.id())}">
                        @endif
                    </td>
                    <th scope="row">
                        <a href="/admin/samples/${s.id()}" hx-get="/admin/samples/${s.id()}" hx-target="#sample-drawer"
                           hx-swap="innerHTML" hx-push-url="false">#${s.id()}</a>
                        <span class="text-help">${layout.t("sample.type." + s.type().name())}</span>
                    </th>
                    <td><span class="badge ${Badges.sample(s.status())}"><span class="badge__symbol" aria-hidden="true">${layout.t("sample.status.symbol." + s.status().name())}</span>${layout.t("sample.status." + s.status().name())}</span></td>
                    <td>
                        <ul class="flex flex-wrap gap-1">
                            @for(var c : s.checks())
                            <li><span class="badge ${Badges.check(c.status())}" title="${layout.t("check.status." + c.status().name())}"><span class="badge__symbol" aria-hidden="true">${layout.t("check.status.symbol." + c.status().name())}</span>${layout.t("check.code." + c.code().name())}<span class="sr-only">: ${layout.t("check.status." + c.status().name())}</span></span></li>
                            @endfor
                        </ul>
                    </td>
                    <td>@if(s.domain() != null)<code>${s.domain()}</code>@else—@endif</td>
                    <td class="table__num">
                        @if(s.tokenCount() == null)
                        —
                        @elseif(s.tokenCountExact())
                        ${integer(s.tokenCount())}
                        @else
                        <span title="${layout.t("samples.tokens.estimateHint")}">≈ ${integer(s.tokenCount())}</span>
                        <span class="text-help">${layout.t("samples.tokens.estimate")}</span>
                        @endif
                    </td>
                    <td><time datetime="${isoDateTime(s.createdAt())}">${dateTime(s.createdAt())}</time></td>
                </tr>
                @endfor
                </tbody>
            </table>
            <fieldset class="grid min-w-0 grid-cols-1 gap-4 md:grid-cols-4 md:items-end">
                <legend class="section-title">${layout.t("samples.bulk.title")}</legend>
                <div class="field">
                    <label class="field__label" for="samples-bulk-action">${layout.t("samples.bulk.action")}</label>
                    <select class="field__input" id="samples-bulk-action" name="action" required>
                        <option value="approve">${layout.t("samples.bulk.approve")}</option>
                        <option value="reject" selected="${"reject".equals(f.action())}">${layout.t("samples.bulk.reject")}</option>
                    </select>
                </div>
                <div class="field">
                    <label class="field__label" for="samples-bulk-reason">${layout.t("samples.bulk.reason")}</label>
                    <select class="field__input" id="samples-bulk-reason" name="reason"
                            aria-invalid="${f.error("reason") != null ? "true" : null}"
                            aria-describedby="${f.error("reason") != null ? "samples-bulk-reason-error" : null}">
                        <option value="">${layout.t("samples.reject.choose")}</option>
                        @for(var r : RejectionReason.values())
                        <option value="${r.name()}" selected="${r.name().equals(f.reason())}">${layout.t("sample.rejection." + r.name())}</option>
                        @endfor
                    </select>
                    @if(f.error("reason") != null)
                    <p class="field__error" id="samples-bulk-reason-error"><span aria-hidden="true">✗ </span>${f.error("reason")}</p>
                    @endif
                </div>
                <div class="field">
                    <label class="field__label" for="samples-bulk-comment">${layout.t("samples.reject.comment")}</label>
                    <input class="field__input" id="samples-bulk-comment" name="comment" maxlength="500" autocomplete="off"
                           value="${f.comment()}"
                           aria-invalid="${f.error("comment") != null ? "true" : null}"
                           aria-describedby="${f.error("comment") != null ? "samples-bulk-comment-error" : null}">
                    @if(f.error("comment") != null)
                    <p class="field__error" id="samples-bulk-comment-error"><span aria-hidden="true">✗ </span>${f.error("comment")}</p>
                    @endif
                </div>
                <button class="btn" type="submit">${layout.t("samples.bulk.submit")}</button>
            </fieldset>
        </form>
        @endif
        @if(samples.previousHref() != null || samples.nextHref() != null)
        <nav class="flex gap-4" aria-label="${layout.t("samples.pages")}">
            @if(samples.previousHref() != null)
            <a href="${samples.previousHref()}" hx-get="${samples.previousHref()}" hx-push-url="true" rel="prev">${layout.t("samples.previous")}</a>
            @endif
            @if(samples.nextHref() != null)
            <a href="${samples.nextHref()}" hx-get="${samples.nextHref()}" hx-push-url="true" rel="next">${layout.t("samples.next")}</a>
            @endif
        </nav>
        @endif
    </div>
</section>
