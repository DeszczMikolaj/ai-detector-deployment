@import detector.admin.web.ui.LayoutContext
@import detector.admin.application.view.LlmCatalogEntry
@import java.util.List
@import static detector.admin.web.ui.Formats.*
@param LayoutContext layout
@param List<LlmCatalogEntry> generators
@template.layout.page(layout = layout, title = layout.t("generators.title"), content = @`
<div>
    <p class="micro-label">${layout.t("generators.label")}</p>
    <h1 class="page-title">${layout.t("generators.title")}</h1>
    <p class="text-help">${layout.t("generators.lead")}</p>
</div>
<section class="panel" aria-labelledby="generators-table-title" tabindex="0">
    <h2 class="section-title sr-only" id="generators-table-title">${layout.t("generators.title")}</h2>
    @if(generators.isEmpty())
    <p class="text-help">${layout.t("generators.none")}</p>
    @else
    <table class="table">
        <caption class="sr-only">${layout.t("generators.caption")}</caption>
        <thead>
        <tr>
            <th scope="col">${layout.t("generators.col.model")}</th>
            <th scope="col">${layout.t("generators.col.quantization")}</th>
            <th scope="col" class="table__num">${layout.t("generators.col.size")}</th>
            <th scope="col">${layout.t("generators.col.sha256")}</th>
            <th scope="col">${layout.t("generators.col.license")}</th>
            <th scope="col">${layout.t("generators.col.revision")}</th>
            <th scope="col">${layout.t("generators.col.active")}</th>
            <th scope="col" class="table__num">${layout.t("generators.col.samples")}</th>
        </tr>
        </thead>
        <tbody>
        @for(var g : generators)
        <tr>
            <th scope="row"><code>${g.family()}-${g.version()}</code></th>
            <td><code>${g.quantization()}</code></td>
            <td class="table__num">${bytes(g.sizeBytes())}</td>
            <td><code title="${g.sha256()}">${hashPrefix(g.sha256())}</code>
                <span class="sr-only">${layout.t("generators.sha256.full", g.sha256())}</span></td>
            <td>${g.license()}</td>
            <td>@if(g.hfRevision() != null)<code>${hashPrefix(g.hfRevision())}</code>@else—@endif</td>
            <td>
                @if(g.active())
                <span class="badge badge--ok"><span class="badge__symbol" aria-hidden="true">●</span>${layout.t("generators.active")}</span>
                @else
                <span class="badge badge--neutral"><span class="badge__symbol" aria-hidden="true">○</span>${layout.t("generators.inactive")}</span>
                @endif
            </td>
            <td class="table__num">${integer(g.samplesGenerated())}</td>
        </tr>
        @endfor
        </tbody>
    </table>
    @endif
</section>
`)
