@import detector.admin.web.ui.LayoutContext
@import detector.admin.web.ui.Badges
@import detector.admin.application.view.ModelDetail
@import detector.admin.application.view.SliceType
@import detector.admin.web.models.ActionForm
@import java.util.List
@import detector.admin.web.ui.Charts
@import static detector.admin.web.ui.Formats.*
@param LayoutContext layout
@param ModelDetail detail
@param List<ActionForm> actions
@param String done = null
!{var m = detail.model();}
@template.layout.page(layout = layout, title = layout.t("model.title", m.version()), content = @`
<div>
    <p class="micro-label"><a href="/admin/models">${layout.t("models.title")}</a></p>
    <h1 class="page-title">${layout.t("model.title", m.version())}</h1>
    <p><span class="badge ${Badges.model(m.status())}"><span class="badge__symbol" aria-hidden="true">${layout.t("model.status.symbol." + m.status().name())}</span>${layout.t("model.status." + m.status().name())}</span></p>
</div>

@if(done != null)
<p class="toast toast--ok" role="status"><span class="toast__symbol" aria-hidden="true">✓</span>${layout.t("action.done." + done, m.version())}</p>
@endif

@if(!actions.isEmpty())
<section class="panel" aria-labelledby="actions-title" id="actions">
    <div class="panel__header"><span class="panel__label">${layout.t("action.label")}</span></div>
    <h2 class="section-title" id="actions-title">${layout.t("action.title")}</h2>
    <div class="flex flex-wrap gap-2">
        @for(var a : actions)
        <a class="btn ${a.action().equals(ActionForm.REJECT) ? "btn--danger" : a.action().equals(ActionForm.PROMOTE) ? "" : "btn--secondary"}"
           href="${a.confirmUrl()}" data-dialog-open="${a.dialogId()}">${layout.t("action." + a.action() + ".open", a.version())}</a>
        @endfor
    </div>
    @for(var a : actions)
    <dialog class="dialog" id="${a.dialogId()}" aria-labelledby="${a.dialogId()}-title">
        <div class="dialog__header">
            <h2 class="dialog__title" id="${a.dialogId()}-title">${layout.t("action." + a.action() + ".title", a.version())}</h2>
        </div>
        <div class="dialog__body">
            @if(a.action().equals(ActionForm.PROMOTE))
            @template.models.form.promote(layout = layout, form = a, inDialog = true)
            @elseif(a.action().equals(ActionForm.ROLLBACK))
            @template.models.form.rollback(layout = layout, form = a, inDialog = true)
            @else
            @template.models.form.reject(layout = layout, form = a, inDialog = true)
            @endif
        </div>
    </dialog>
    @endfor
</section>
@endif

<section class="panel" aria-labelledby="model-summary-title">
    <div class="panel__header"><span class="panel__label">${layout.t("model.summary.label")}</span></div>
    <h2 class="section-title" id="model-summary-title">${layout.t("model.summary.title")}</h2>
    <dl class="grid grid-cols-2 gap-x-4 gap-y-1 text-sm md:grid-cols-4">
        <dt>${layout.t("models.col.created")}</dt>
        <dd><time datetime="${isoDateTime(m.createdAt())}">${dateTime(m.createdAt())}</time></dd>
        <dt>${layout.t("model.summary.championFrom")}</dt>
        <dd>@if(m.championFrom() != null)<time datetime="${isoDateTime(m.championFrom())}">${dateTime(m.championFrom())}</time>@else—@endif</dd>
        <dt>${layout.t("model.summary.championTo")}</dt>
        <dd>@if(m.championTo() != null)<time datetime="${isoDateTime(m.championTo())}">${dateTime(m.championTo())}</time>@elseif(m.championFrom() != null)${layout.t("models.championNow")}@else—@endif</dd>
        <dt>${layout.t("models.col.run")}</dt>
        <dd>@if(m.runId() != null)<span class="num">#${m.runId()}</span>@else—@endif</dd>
        <dt>${layout.t("models.col.rocAuc")}</dt><dd class="num">${decimal(m.rocAuc(), 3)}</dd>
        <dt>${layout.t("models.col.fpr")}</dt><dd class="num">${decimal(m.fprAtAiMin(), 3)}</dd>
        <dt>${layout.t("model.summary.featureSchema")}</dt><dd><code>${m.featureSchemaVersion()}</code></dd>
        <dt>${layout.t("model.summary.spacy")}</dt><dd><code>${m.spacyModel()}</code></dd>
    </dl>
</section>

@if(detail.evaluation().isEmpty())
<section class="panel" aria-labelledby="report-none-title">
    <h2 class="section-title" id="report-none-title">${layout.t("report.title")}</h2>
    <p class="text-help">${layout.t("report.none")}</p>
</section>
@else
!{var r = detail.evaluation().get();}
<section class="panel ${r.promotable() ? "" : "panel--emphasis"}" aria-labelledby="gates-title" tabindex="0">
    <div class="panel__header"><span class="panel__label">${layout.t("report.gates.label")}</span></div>
    <h2 class="section-title" id="gates-title">${layout.t("report.gates.title")}</h2>
    <p>
        @if(r.championVersion() != null)
        ${layout.t("report.versus", r.challengerVersion(), r.championVersion())}
        @else
        ${layout.t("report.versusNone", r.challengerVersion())}
        @endif
        · ${layout.t("report.testSet", r.testSet(), r.testSetSize())}
    </p>
    <p id="promotable-summary">
        @if(r.promotable())
        <span class="badge badge--ok"><span class="badge__symbol" aria-hidden="true">✓</span>${layout.t("report.promotable.yes")}</span>
        @else
        <span class="badge badge--danger"><span class="badge__symbol" aria-hidden="true">✗</span>${layout.t("report.promotable.no")}</span>
        @endif
    </p>
    <table class="table" id="gates">
        <caption class="sr-only">${layout.t("report.gates.title")}</caption>
        <thead>
        <tr>
            <th scope="col">${layout.t("report.gates.col.gate")}</th>
            <th scope="col">${layout.t("report.gates.col.rule")}</th>
            <th scope="col" class="table__num">${layout.t("report.col.champion")}</th>
            <th scope="col" class="table__num">${layout.t("report.col.challenger")}</th>
            <th scope="col" class="table__num">${layout.t("report.col.delta")}</th>
            <th scope="col" class="table__num">${layout.t("report.col.ci")}</th>
            <th scope="col">${layout.t("report.gates.col.result")}</th>
        </tr>
        </thead>
        <tbody>
        @for(var g : r.gates())
        <tr>
            <th scope="row"><code>${g.code()}</code> ${g.label()}</th>
            <td>${g.rule()}@if(g.detail() != null)<br><span class="text-help">${g.detail()}</span>@endif</td>
            <td class="table__num">${decimal(g.championValue(), 3)}</td>
            <td class="table__num">${decimal(g.challengerValue(), 3)}</td>
            <td class="table__num">${signed(g.delta(), 3)}</td>
            <td class="table__num">@if(g.ciLow() != null && g.ciHigh() != null)[${signed(g.ciLow(), 3)}; ${signed(g.ciHigh(), 3)}]@else—@endif</td>
            <td>
                <span class="badge ${Badges.gate(g.passed(), g.blocking())}"><span class="badge__symbol" aria-hidden="true">${g.passed() ? "✓" : "✗"}</span>${layout.t(g.passed() ? "report.gate.passed" : "report.gate.failed")}</span>
                <span class="text-help">${layout.t(g.blocking() ? "report.gate.blocking" : "report.gate.informative")}</span>
            </td>
        </tr>
        @endfor
        </tbody>
    </table>
</section>

<section class="panel" aria-labelledby="metrics-title" tabindex="0">
    <h2 class="section-title" id="metrics-title">${layout.t("report.metrics.title")}</h2>
    <table class="table">
        <caption class="sr-only">${layout.t("report.metrics.title")}</caption>
        <thead>
        <tr>
            <th scope="col">${layout.t("report.metrics.col.metric")}</th>
            <th scope="col" class="table__num">${layout.t("report.col.champion")}</th>
            <th scope="col" class="table__num">${layout.t("report.col.challenger")}</th>
            <th scope="col" class="table__num">${layout.t("report.col.delta")}</th>
            <th scope="col" class="table__num">${layout.t("report.col.ci")}</th>
        </tr>
        </thead>
        <tbody>
        @for(var x : r.metrics())
        <tr>
            <th scope="row"><code>${x.metric()}</code></th>
            <td class="table__num">${decimal(x.champion(), 3)}</td>
            <td class="table__num">${decimal(x.challenger(), 3)}</td>
            <td class="table__num">${signed(x.delta(), 3)}</td>
            <td class="table__num">@if(x.ciLow() != null && x.ciHigh() != null)[${signed(x.ciLow(), 3)}; ${signed(x.ciHigh(), 3)}]@else—@endif</td>
        </tr>
        @endfor
        </tbody>
    </table>
</section>

@for(var type : SliceType.values())
!{var rows = r.slices().stream().filter(s -> s.type() == type).toList();}
@if(!rows.isEmpty())
<section class="panel" aria-labelledby="slices-${type.name()}-title" tabindex="0">
    <h2 class="section-title" id="slices-${type.name()}-title">${layout.t("report.slices.title." + type.name())}</h2>
    <table class="table">
        <caption class="sr-only">${layout.t("report.slices.title." + type.name())}</caption>
        <thead>
        <tr>
            <th scope="col">${layout.t("report.slices.col.value." + type.name())}</th>
            <th scope="col" class="table__num">${layout.t("report.slices.col.n")}</th>
            <th scope="col" class="table__num">${layout.t("report.col.champion")}</th>
            <th scope="col" class="table__num">${layout.t("report.col.challenger")}</th>
            <th scope="col" class="table__num">${layout.t("report.col.delta")}</th>
            <th scope="col">${layout.t("report.gates.col.result")}</th>
        </tr>
        </thead>
        <tbody>
        @for(var s : rows)
        <tr>
            <th scope="row">${s.value()}</th>
            <td class="table__num">${integer(s.n())}</td>
            <td class="table__num">${decimal(s.championRocAuc(), 3)}</td>
            <td class="table__num">${decimal(s.challengerRocAuc(), 3)}</td>
            <td class="table__num">${signed(s.delta(), 3)}</td>
            <td><span class="badge ${Badges.gate(s.passed(), true)}"><span class="badge__symbol" aria-hidden="true">${s.passed() ? "✓" : "✗"}</span>${layout.t(s.passed() ? "report.gate.passed" : "report.gate.failed")}</span></td>
        </tr>
        @endfor
        </tbody>
    </table>
</section>
@endif
@endfor

<section class="panel" aria-labelledby="calibration-title" tabindex="0">
    <h2 class="section-title" id="calibration-title">${layout.t("report.calibration.title")}</h2>
    <p>${layout.t("report.calibration.ece")} — ${layout.t("report.col.champion")}: <span class="num">${decimal(r.calibration().eceChampion(), 3)}</span>,
        ${layout.t("report.col.challenger")}: <span class="num">${decimal(r.calibration().eceChallenger(), 3)}</span></p>
    @if(r.calibration().challenger().isEmpty())
    <p class="text-help">${layout.t("report.calibration.none")}</p>
    @else
    <div class="grid gap-6 md:grid-cols-2 md:items-start">
    <figure class="m-0">
        <%-- Obraz danych z tabeli obok (dostępność: tabela jest odpowiednikiem tekstowym). --%>
        <svg class="w-full max-w-[20rem] border border-line-1 bg-paper-0" viewBox="-2 -2 104 104" aria-hidden="true"
             focusable="false">
            <line x1="0" y1="100" x2="100" y2="0" class="stroke-line-3" stroke-width="0.5" stroke-dasharray="2 2"/>
            @if(!r.calibration().champion().isEmpty())
            <polyline points="${Charts.calibrationPoints(r.calibration().champion())}" fill="none" class="stroke-ink-3"
                      stroke-width="1" stroke-dasharray="4 2"/>
            @endif
            <polyline points="${Charts.calibrationPoints(r.calibration().challenger())}" fill="none" class="stroke-ink-1"
                      stroke-width="1.5"/>
        </svg>
        <figcaption class="text-help">${layout.t("report.calibration.chart", r.challengerVersion())}</figcaption>
    </figure>
    <table class="table">
        <caption>${layout.t("report.calibration.caption", r.challengerVersion())}</caption>
        <thead>
        <tr>
            <th scope="col">${layout.t("report.calibration.col.bin")}</th>
            <th scope="col" class="table__num">${layout.t("report.calibration.col.predicted")}</th>
            <th scope="col" class="table__num">${layout.t("report.calibration.col.observed")}</th>
            <th scope="col" class="table__num">${layout.t("report.slices.col.n")}</th>
        </tr>
        </thead>
        <tbody>
        @for(var b : r.calibration().challenger())
        <tr>
            <th scope="row" class="table__num">${decimal(b.from(), 1)}–${decimal(b.to(), 1)}</th>
            <td class="table__num">${decimal(b.meanPredicted(), 2)}</td>
            <td class="table__num">${decimal(b.observedRate(), 2)}</td>
            <td class="table__num">${integer(b.n())}</td>
        </tr>
        @endfor
        </tbody>
    </table>
    </div>
    @endif
</section>

<section class="panel" aria-labelledby="confusion-title">
    <h2 class="section-title" id="confusion-title">${layout.t("report.confusion.title")}</h2>
    @if(r.confusion().isEmpty())
    <p class="text-help">${layout.t("report.confusion.none")}</p>
    @endif
    <div class="grid gap-6 md:grid-cols-2">
        @for(var c : r.confusion())
        <table class="table">
            <caption>${layout.t("report.confusion.caption", c.modelVersion(), decimal(c.threshold(), 2))}</caption>
            <thead>
            <tr>
                <td></td>
                <th scope="col">${layout.t("report.confusion.predictedHuman")}</th>
                <th scope="col">${layout.t("report.confusion.predictedAi")}</th>
            </tr>
            </thead>
            <tbody>
            <tr>
                <th scope="row">${layout.t("report.confusion.actualHuman")}</th>
                <td class="table__num">${integer(c.tn())} <span class="text-help">(${percent(Charts.share(c.tn(), c.fp()), 1)})</span></td>
                <td class="table__num">${integer(c.fp())} <span class="text-help">(${percent(Charts.share(c.fp(), c.tn()), 1)})</span></td>
            </tr>
            <tr>
                <th scope="row">${layout.t("report.confusion.actualAi")}</th>
                <td class="table__num">${integer(c.fn())} <span class="text-help">(${percent(Charts.share(c.fn(), c.tp()), 1)})</span></td>
                <td class="table__num">${integer(c.tp())} <span class="text-help">(${percent(Charts.share(c.tp(), c.fn()), 1)})</span></td>
            </tr>
            </tbody>
        </table>
        @endfor
    </div>
</section>

<section class="panel" aria-labelledby="importance-title" tabindex="0">
    <h2 class="section-title" id="importance-title">${layout.t("report.importance.title")}</h2>
    @if(r.importance().isEmpty())
    <p class="text-help">${layout.t("report.importance.none")}</p>
    @else
    <table class="table">
        <caption class="sr-only">${layout.t("report.importance.title")}</caption>
        <thead>
        <tr>
            <th scope="col">${layout.t("report.importance.col.feature")}</th>
            <th scope="col" class="table__num">${layout.t("report.importance.col.champion")}</th>
            <th scope="col" class="table__num">${layout.t("report.importance.col.challenger")}</th>
        </tr>
        </thead>
        <tbody>
        @for(var i : r.importance())
        <tr>
            <th scope="row">${i.labelPl() != null ? i.labelPl() : layout.featureLabel(i.feature())} <code class="text-help">${i.feature()}</code></th>
            <td class="table__num">${decimal(i.meanAbsShapChampion(), 3)}@if(i.rankChampion() > 0) <span class="text-help">(#${i.rankChampion()})</span>@endif</td>
            <td class="table__num">${decimal(i.meanAbsShapChallenger(), 3)} <span class="text-help">(#${i.rankChallenger()})</span></td>
        </tr>
        @endfor
        </tbody>
    </table>
    @endif
</section>

<section class="panel" aria-labelledby="dataset-title" tabindex="0">
    <h2 class="section-title" id="dataset-title">${layout.t("report.dataset.title")}</h2>
    !{var d = r.dataset();}
    <dl class="grid grid-cols-2 gap-x-4 gap-y-1 text-sm md:grid-cols-4">
        <dt>${layout.t("report.dataset.total")}</dt><dd class="num">${integer(d.samplesTotal())}</dd>
        <dt>${layout.t("report.dataset.human")}</dt><dd class="num">${integer(d.samplesHuman())}</dd>
        <dt>${layout.t("report.dataset.ai")}</dt><dd class="num">${integer(d.samplesAi())}</dd>
        <dt>${layout.t("report.dataset.testSet")}</dt><dd><code>${d.testSet()}</code> (<span class="num">${integer(d.testSetSize())}</span>)</dd>
        <dt>${layout.t("report.dataset.manifest")}</dt><dd class="md:col-span-3"><code>${d.manifestUri()}</code></dd>
    </dl>
    @if(!d.generators().isEmpty())
    <table class="table">
        <caption>${layout.t("report.dataset.generators")}</caption>
        <thead>
        <tr>
            <th scope="col">${layout.t("report.dataset.col.generator")}</th>
            <th scope="col" class="table__num">${layout.t("report.dataset.col.share")}</th>
        </tr>
        </thead>
        <tbody>
        @for(var g : d.generators())
        <tr><th scope="row"><code>${g.generator()}</code></th><td class="table__num">${percent(g.share(), 0)}</td></tr>
        @endfor
        </tbody>
    </table>
    @endif
</section>
@endif
`)
