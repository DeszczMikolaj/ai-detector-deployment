@import detector.admin.web.ui.LayoutContext
@import detector.admin.web.samples.SamplesView
@param LayoutContext layout
@param SamplesView samples
@template.layout.page(layout = layout, title = layout.t("samples.title"), content = @`
<div class="flex flex-wrap items-end gap-4">
    <div>
        <p class="micro-label">${layout.t("samples.label")}</p>
        <h1 class="page-title">${layout.t("samples.title")}</h1>
        <p class="text-help">${layout.t("samples.lead")}</p>
    </div>
    <div class="ml-auto flex gap-2">
        <a class="btn" href="/admin/samples/new">${layout.t("samples.add")}</a>
        <a class="btn btn--secondary" href="/admin/samples/import">${layout.t("samples.import")}</a>
    </div>
</div>
<div class="grid gap-6 lg:grid-cols-[2fr_1fr]">
    @template.samples.section(layout = layout, samples = samples)
    <aside id="sample-drawer" class="panel" aria-label="${layout.t("samples.drawer.label")}">
        <p class="text-help">${layout.t("samples.drawer.empty")}</p>
    </aside>
</div>
`)
