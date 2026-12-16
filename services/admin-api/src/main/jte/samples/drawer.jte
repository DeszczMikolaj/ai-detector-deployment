@import detector.admin.web.ui.LayoutContext
@import detector.admin.web.ui.Badges
@import detector.admin.web.samples.SampleForm
@import detector.admin.application.view.SampleDetail
@import detector.admin.application.view.SampleStatus
@import detector.admin.application.view.RejectionReason
@import java.util.List
@import static detector.admin.web.ui.Formats.*
@param LayoutContext layout
@param SampleDetail detail
@param SampleForm form
@param List<RejectionReason> reasons
@param String done = null
!{var s = detail.row();}
<div id="sample-detail" class="grid gap-4">
    <div class="flex flex-wrap items-center gap-2">
        <h2 class="section-title" id="sample-detail-title" tabindex="-1" data-autofocus>${layout.t("sample.title", s.id())}</h2>
        <span class="badge ${Badges.sample(s.status())}"><span class="badge__symbol" aria-hidden="true">${layout.t("sample.status.symbol." + s.status().name())}</span>${layout.t("sample.status." + s.status().name())}</span>
    </div>
    @if(done != null)
    <p class="toast toast--ok" role="status"><span class="toast__symbol" aria-hidden="true">✓</span>${layout.t("sample.done." + done, s.id())}</p>
    @endif
    <dl class="grid grid-cols-2 gap-x-4 gap-y-1 text-sm">
        <dt>${layout.t("samples.col.type")}</dt><dd>${layout.t("sample.type." + s.type().name())}</dd>
        <dt>${layout.t("samples.col.domain")}</dt><dd>@if(s.domain() != null)<code>${s.domain()}</code>@else—@endif</dd>
        <dt>${layout.t("sample.license")}</dt><dd>@if(s.license() != null)${s.license()}@else—@endif</dd>
        <dt>${layout.t("samples.col.tokens")}</dt>
        <dd>
            @if(s.tokenCount() == null)
            —
            @elseif(s.tokenCountExact())
            <span class="num">${integer(s.tokenCount())}</span>
            @else
            <span class="num">≈ ${integer(s.tokenCount())}</span> <span class="text-help">${layout.t("samples.tokens.estimateLong")}</span>
            @endif
        </dd>
        <dt>${layout.t("samples.col.created")}</dt>
        <dd><time datetime="${isoDateTime(s.createdAt())}">${dateTime(s.createdAt())}</time>@if(s.createdBy() != null) · ${s.createdBy()}@endif</dd>
        <dt>${layout.t("sample.source")}</dt><dd>@if(detail.sourceRef() != null)${detail.sourceRef()}@else—@endif</dd>
        <dt>${layout.t("sample.note")}</dt><dd>@if(detail.note() != null)${detail.note()}@else—@endif</dd>
        <dt>${layout.t("sample.hash")}</dt><dd><code title="${detail.textHash()}">${hashPrefix(detail.textHash())}</code></dd>
    </dl>

    <h3 class="section-title">${layout.t("sample.checks")}</h3>
    @if(s.checks().isEmpty())
    <p class="text-help">${layout.t("sample.checks.none")}</p>
    @else
    <ul class="grid gap-1 text-sm">
        @for(var c : s.checks())
        <li>
            <span class="badge ${Badges.check(c.status())}"><span class="badge__symbol" aria-hidden="true">${layout.t("check.status.symbol." + c.status().name())}</span>${layout.t("check.status." + c.status().name())}</span>
            ${layout.t("check.code." + c.code().name())}
            <span class="text-help">(${layout.t("check.source." + c.source().name())})</span>
            @if(c.detail() != null)<span class="text-help">— ${c.detail()}</span>@endif
        </li>
        @endfor
    </ul>
    @endif

    @if(detail.rejection().isPresent())
    !{var r = detail.rejection().get();}
    <p class="field__error">
        <span aria-hidden="true">✗ </span>${layout.t("sample.rejectedBecause", layout.t("sample.rejection." + r.reason().name()))}
        @if(r.comment() != null): ${r.comment()}@endif
        <span class="text-help">(@if(r.by() != null)${r.by()}, @endif<time datetime="${isoDateTime(r.at())}">${dateTime(r.at())}</time>)</span>
    </p>
    @endif

    @if(detail.origin().isPresent())
    !{var o = detail.origin().get();}
    <p class="text-sm">${layout.t("sample.origin", o.sampleId())} <code>${o.generator()}</code> · ${o.mode()} · ${layout.t("sample.template", o.templateVersion())}</p>
    @endif
    @if(!detail.derived().isEmpty())
    <p class="text-sm">${layout.t("sample.derived", detail.derived().size())}
        @for(var d : detail.derived())<a href="/admin/samples/${d.sampleId()}">#${d.sampleId()}</a> @endfor</p>
    @endif

    <h3 class="section-title">${layout.t("sample.text")}</h3>
    <div class="prose-read panel whitespace-pre-wrap break-words" tabindex="0" aria-label="${layout.t("sample.text")}">${detail.text()}</div>

    @if(s.status() == SampleStatus.PENDING)
    <div class="grid gap-4">
        <form method="post" action="/admin/samples/${s.id()}/approve" hx-post="/admin/samples/${s.id()}/approve"
              hx-target="#sample-detail" hx-swap="outerHTML" hx-disabled-elt="find button">
            @if(layout.csrf().isPresent())
            <input type="hidden" name="${layout.csrf().get().parameterName()}" value="${layout.csrf().get().token()}">
            @endif
            <button class="btn" type="submit">${layout.t("sample.approve")}</button>
        </form>
        <form class="grid gap-2" method="post" action="/admin/samples/${s.id()}/reject"
              hx-post="/admin/samples/${s.id()}/reject" hx-target="#sample-detail" hx-swap="outerHTML"
              hx-disabled-elt="find button">
            @if(layout.csrf().isPresent())
            <input type="hidden" name="${layout.csrf().get().parameterName()}" value="${layout.csrf().get().token()}">
            @endif
            <div class="field">
                <label class="field__label" for="sample-reject-reason">${layout.t("samples.bulk.reason")}</label>
                <select class="field__input" id="sample-reject-reason" name="reason" required
                        aria-invalid="${form.error("reason") != null ? "true" : null}"
                        aria-describedby="${form.error("reason") != null ? "sample-reject-reason-error" : null}">
                    <option value="">${layout.t("samples.reject.choose")}</option>
                    @for(var r : reasons)
                    <option value="${r.name()}" selected="${r.name().equals(form.value("reason"))}">${layout.t("sample.rejection." + r.name())}</option>
                    @endfor
                </select>
                @if(form.error("reason") != null)
                <p class="field__error" id="sample-reject-reason-error"><span aria-hidden="true">✗ </span>${form.error("reason")}</p>
                @endif
            </div>
            <div class="field">
                <label class="field__label" for="sample-reject-comment">${layout.t("samples.reject.comment")}</label>
                <input class="field__input" id="sample-reject-comment" name="comment" maxlength="500" autocomplete="off"
                       value="${form.value("comment")}"
                       aria-invalid="${form.error("comment") != null ? "true" : null}"
                       aria-describedby="sample-reject-comment-hint${form.error("comment") != null ? " sample-reject-comment-error" : ""}">
                <p class="field__hint" id="sample-reject-comment-hint">${layout.t("samples.reject.commentHint")}</p>
                @if(form.error("comment") != null)
                <p class="field__error" id="sample-reject-comment-error"><span aria-hidden="true">✗ </span>${form.error("comment")}</p>
                @endif
            </div>
            <button class="btn btn--danger" type="submit">${layout.t("sample.reject")}</button>
        </form>
    </div>
    @endif
    <p><a href="/admin/samples/${s.id()}">${layout.t("sample.permalink")}</a></p>
</div>
