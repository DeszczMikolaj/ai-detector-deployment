@import detector.admin.web.ui.LayoutContext
@import detector.admin.web.ui.Badges
@import detector.admin.application.view.ModelRow
@import java.util.List
@import static detector.admin.web.ui.Formats.*
@param LayoutContext layout
@param List<ModelRow> models
@template.layout.page(layout = layout, title = layout.t("models.title"), content = @`
<div>
    <p class="micro-label">${layout.t("models.label")}</p>
    <h1 class="page-title">${layout.t("models.title")}</h1>
    <p class="text-help">${layout.t("models.lead")}</p>
</div>
<section class="panel" aria-labelledby="models-table-title">
    <h2 class="section-title sr-only" id="models-table-title">${layout.t("models.title")}</h2>
    @if(models.isEmpty())
    <p class="text-help">${layout.t("models.none")}</p>
    @else
    <table class="table">
        <caption class="sr-only">${layout.t("models.caption")}</caption>
        <thead>
        <tr>
            <th scope="col">${layout.t("models.col.version")}</th>
            <th scope="col">${layout.t("models.col.status")}</th>
            <th scope="col">${layout.t("models.col.created")}</th>
            <th scope="col">${layout.t("models.col.championPeriod")}</th>
            <th scope="col" class="table__num">${layout.t("models.col.rocAuc")}</th>
            <th scope="col" class="table__num">${layout.t("models.col.fpr")}</th>
            <th scope="col">${layout.t("models.col.features")}</th>
            <th scope="col">${layout.t("models.col.run")}</th>
        </tr>
        </thead>
        <tbody>
        @for(var m : models)
        <tr>
            <th scope="row"><a href="/admin/models/${m.version()}">${m.version()}</a></th>
            <td><span class="badge ${Badges.model(m.status())}"><span class="badge__symbol" aria-hidden="true">${layout.t("model.status.symbol." + m.status().name())}</span>${layout.t("model.status." + m.status().name())}</span></td>
            <td><time datetime="${isoDateTime(m.createdAt())}">${dateTime(m.createdAt())}</time></td>
            <td>
                @if(m.championFrom() != null)
                <time datetime="${isoDateTime(m.championFrom())}">${dateTime(m.championFrom())}</time>
                – @if(m.championTo() != null)<time datetime="${isoDateTime(m.championTo())}">${dateTime(m.championTo())}</time>@else${layout.t("models.championNow")}@endif
                @else
                —
                @endif
            </td>
            <td class="table__num">${decimal(m.rocAuc(), 3)}</td>
            <td class="table__num">${decimal(m.fprAtAiMin(), 3)}</td>
            <td><code>${m.featureSchemaVersion()}</code> · <code>${m.spacyModel()}</code></td>
            <td>@if(m.runId() != null)<span class="num">#${m.runId()}</span>@else—@endif</td>
        </tr>
        @endfor
        </tbody>
    </table>
    @endif
</section>
`)
