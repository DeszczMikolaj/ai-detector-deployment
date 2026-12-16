@import detector.admin.web.ui.LayoutContext
@import detector.admin.application.view.PromotionStatusView
@import detector.admin.application.view.PromotionStatus
@import java.time.Duration
@import static detector.admin.web.ui.Formats.*
@param LayoutContext layout
@param PromotionStatusView promotion
@param Duration elapsed
!{var running = !promotion.terminal();}
<section id="promotion-status" class="panel grid gap-4" aria-labelledby="promotion-status-title"
         data-status="${promotion.status().name()}"
         hx-get="${running ? "/admin/promotions/" + promotion.id() + "/fragments/status" : null}"
         hx-trigger="${running ? "every 2s" : null}"
         hx-target="${running ? "this" : null}"
         hx-swap="${running ? "outerHTML" : null}">
    <div class="panel__header"><span class="panel__label">${layout.t("promotion.label", promotion.id())}</span></div>
    <h2 class="section-title" id="promotion-status-title">
        @if(promotion.status() == PromotionStatus.RUNNING)
        <span class="badge badge--running"><span class="badge__symbol" aria-hidden="true">●</span>${layout.t("promotion.status.RUNNING")}</span>
        @elseif(promotion.status() == PromotionStatus.DONE)
        <span class="badge badge--ok"><span class="badge__symbol" aria-hidden="true">✓</span>${layout.t("promotion.status.DONE")}</span>
        @else
        <span class="badge badge--danger"><span class="badge__symbol" aria-hidden="true">✗</span>${layout.t("promotion.status.FAILED")}</span>
        @endif
    </h2>
    @if(running)
    <div class="wait-line" role="progressbar" aria-label="${layout.t("promotion.waiting")}"></div>
    <p>${layout.t("promotion.running", duration(elapsed))}</p>
    @elseif(promotion.status() == PromotionStatus.DONE)
    <p role="status">
        ${layout.t("promotion.done", promotion.toVersion())}
        @if(promotion.lambdaVersion() != null) ${layout.t("promotion.lambda", promotion.lambdaVersion())}@endif
        <a href="/admin/models/${promotion.toVersion()}">${layout.t("promotion.openModel", promotion.toVersion())}</a>
    </p>
    @else
    <div role="alert">
        <p>${promotion.error().orElse(layout.t("promotion.failedNoDetail"))}</p>
        <p><strong>
            @if(promotion.fromVersion() != null)
            ${layout.t("promotion.unchanged", promotion.fromVersion())}
            @else
            ${layout.t("promotion.unchangedNone")}
            @endif
        </strong></p>
    </div>
    <p><a href="/admin/models/${promotion.toVersion()}">${layout.t("promotion.openModel", promotion.toVersion())}</a></p>
    @endif
    <dl class="grid grid-cols-2 gap-x-4 gap-y-1 text-sm md:grid-cols-4">
        <dt>${layout.t("promotion.kind")}</dt><dd>${layout.t("promotion.kind." + promotion.kind().name())}</dd>
        <dt>${layout.t("promotion.change")}</dt>
        <dd>@if(promotion.fromVersion() != null)${promotion.fromVersion()} → @endif${promotion.toVersion()}</dd>
        <dt>${layout.t("promotion.started")}</dt>
        <dd><time datetime="${isoDateTime(promotion.startedAt())}">${dateTime(promotion.startedAt())}</time></dd>
        <dt>${layout.t("promotion.finished")}</dt>
        <dd>@if(promotion.finishedAt().isPresent())<time datetime="${isoDateTime(promotion.finishedAt().get())}">${dateTime(promotion.finishedAt().get())}</time> (${duration(elapsed)})@else—@endif</dd>
    </dl>
</section>
