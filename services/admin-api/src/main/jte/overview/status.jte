@import detector.admin.web.ui.LayoutContext
@import detector.admin.application.view.OverviewView
@import detector.admin.application.view.Severity
@import detector.admin.web.overview.AlertRow
@import java.util.List
@import static detector.admin.web.ui.Formats.*
@param LayoutContext layout
@param OverviewView overview
@param List<AlertRow> alerts
<div id="overview-status" class="grid gap-6 md:grid-cols-2"
     hx-get="/admin/fragments/overview-status?v=${overview.version()}" hx-trigger="every 10s"
     hx-target="this" hx-swap="outerHTML">
    <section class="panel" aria-labelledby="champion-title">
        <div class="panel__header"><span class="panel__label">${layout.t("overview.champion.label")}</span></div>
        <h2 class="section-title" id="champion-title">${layout.t("overview.champion.title")}</h2>
        @if(overview.champion().isPresent())
        !{var c = overview.champion().get();}
        <p class="num-xl">${c.version()}</p>
        <dl class="grid grid-cols-2 gap-x-4 gap-y-1 text-sm">
            <dt>${layout.t("overview.champion.since")}</dt>
            <dd><time datetime="${isoDateTime(c.promotedAt())}">${dateTime(c.promotedAt())}</time></dd>
            <dt>${layout.t("overview.champion.rocAuc")}</dt><dd class="num">${decimal(c.rocAuc(), 3)}</dd>
            <dt>${layout.t("overview.champion.fpr")}</dt><dd class="num">${decimal(c.fprAtAiMin(), 3)}</dd>
            <dt>${layout.t("overview.champion.aiMin")}</dt><dd class="num">${decimal(c.aiMin(), 2)}</dd>
            <dt>${layout.t("overview.champion.testSet")}</dt><dd><code>${c.testSet()}</code></dd>
            <dt>${layout.t("overview.champion.features")}</dt>
            <dd><code>${c.featureSchemaVersion()}</code> · <code>${c.spacyModel()}</code></dd>
        </dl>
        @else
        <p class="text-help">${layout.t("overview.champion.none")}</p>
        @endif
    </section>

    <section class="panel" aria-labelledby="samples-title">
        <div class="panel__header"><span class="panel__label">${layout.t("overview.samples.label")}</span></div>
        <h2 class="section-title" id="samples-title">${layout.t("overview.samples.title")}</h2>
        !{var s = overview.samples();}
        <p><span class="num-xl">${integer(s.validatedUnused())}</span> / <span class="num">${integer(s.requiredN())}</span></p>
        <progress class="progress" max="${s.requiredN()}" value="${Math.min(s.validatedUnused(), s.requiredN())}"
                  aria-label="${layout.t("overview.samples.progress")}">${s.validatedUnused()}</progress>
        <p class="text-help">
            @if(s.enough())
            <span aria-hidden="true">✓ </span>${layout.t("overview.samples.enough")}
            @else
            ${layout.t("overview.samples.missing", s.requiredN() - s.validatedUnused())}
            @endif
        </p>
        <p class="text-sm">${layout.t("overview.samples.pending", s.pendingReview())}</p>
    </section>

    <section class="panel" aria-labelledby="run-title">
        <div class="panel__header"><span class="panel__label">${layout.t("overview.run.label")}</span></div>
        <h2 class="section-title" id="run-title">${layout.t("overview.run.title")}</h2>
        @if(overview.run().isPresent())
        !{var r = overview.run().get();}
        <p>
            <span class="badge badge--running"><span class="badge__symbol" aria-hidden="true">●</span>${layout.stateLabel("run.status.", r.status().name())}</span>
            <span class="num">#${r.runId()}</span>
        </p>
        <dl class="grid grid-cols-2 gap-x-4 gap-y-1 text-sm">
            <dt>${layout.t("overview.run.step")}</dt><dd>${r.stepLabel()}</dd>
            @if(r.done() != null && r.total() != null)
            <dt>${layout.t("overview.run.progress")}</dt><dd class="num">${integer(r.done())} / ${integer(r.total())}</dd>
            @endif
            <dt>${layout.t("overview.run.queue")}</dt><dd>${r.queue()}</dd>
            <dt>${layout.t("overview.run.started")}</dt>
            <dd><time datetime="${isoDateTime(r.startedAt())}">${dateTime(r.startedAt())}</time></dd>
        </dl>
        @else
        <p class="text-help">${layout.t("overview.run.none")}</p>
        @endif
    </section>

    <section class="panel" aria-labelledby="alerts-title">
        <div class="panel__header"><span class="panel__label">${layout.t("overview.alerts.label")}</span></div>
        <h2 class="section-title" id="alerts-title">${layout.t("overview.alerts.title")}</h2>
        @if(alerts.isEmpty())
        <p class="text-help"><span aria-hidden="true">✓ </span>${layout.t("overview.alerts.none")}</p>
        @else
        <ul class="grid gap-2">
            @for(var a : alerts)
            <li class="grid gap-1" data-alert-code="${a.code()}">
                <p>
                    <span class="badge ${a.severity() == Severity.ERROR ? "badge--danger" : a.severity() == Severity.WARNING ? "badge--warn" : "badge--neutral"}"><span class="badge__symbol" aria-hidden="true">${layout.t("severity.symbol." + a.severity().name())}</span>${layout.t("severity." + a.severity().name())}</span>
                    @if(a.href() != null)
                    <a href="${a.href()}">${a.title()}</a>
                    @else
                    <span>${a.title()}</span>
                    @endif
                    @if(!a.known())
                    <code>${a.code()}</code>
                    @endif
                </p>
                @if(a.detail() != null)
                <p class="text-help">${a.detail()}</p>
                @endif
                @if(a.since() != null)
                <p class="text-sm">${layout.t("overview.alerts.since")} <time datetime="${isoDateTime(a.since())}">${dateTime(a.since())}</time></p>
                @endif
            </li>
            @endfor
        </ul>
        @endif
    </section>

    <section class="panel md:col-span-2" id="recent" aria-labelledby="recent-title" tabindex="0">
        <div class="panel__header"><span class="panel__label">${layout.t("overview.recent.label")}</span></div>
        <h2 class="section-title" id="recent-title">${layout.t("overview.recent.title")}</h2>
        @if(overview.recent().isEmpty())
        <p class="text-help">${layout.t("overview.recent.none")}</p>
        @else
        <table class="table">
            <caption class="sr-only">${layout.t("overview.recent.title")}</caption>
            <thead>
            <tr>
                <th scope="col">${layout.t("overview.recent.at")}</th>
                <th scope="col">${layout.t("overview.recent.actor")}</th>
                <th scope="col">${layout.t("overview.recent.action")}</th>
                <th scope="col">${layout.t("overview.recent.target")}</th>
            </tr>
            </thead>
            <tbody>
            @for(var e : overview.recent())
            <tr>
                <td><time datetime="${isoDateTime(e.at())}">${dateTime(e.at())}</time></td>
                <td>${e.actor()}</td>
                <td><code>${e.action()}</code></td>
                <td>${e.target()}</td>
            </tr>
            @endfor
            </tbody>
        </table>
        @endif
    </section>
</div>
