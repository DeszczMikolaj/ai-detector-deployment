@import detector.admin.web.ui.LayoutContext
@import detector.admin.web.samples.ImportView
@param LayoutContext layout
@param ImportView importView
@template.layout.page(layout = layout, title = layout.t("samples.import.title"), content = @`
<div>
    <p class="micro-label"><a href="/admin/samples">${layout.t("samples.title")}</a></p>
    <h1 class="page-title">${layout.t("samples.import.title")}</h1>
    <p class="text-help">${layout.t("samples.import.lead")}</p>
</div>
@template.samples.importSection(layout = layout, importView = importView)
`)
