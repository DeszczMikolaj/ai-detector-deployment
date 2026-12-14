@import detector.admin.web.ui.LayoutContext
@import detector.admin.application.view.OverviewView
@param LayoutContext layout
@param OverviewView overview
@template.layout.page(layout = layout, title = layout.t("overview.title"), content = @`
<div>
    <p class="micro-label">${layout.t("overview.label")}</p>
    <h1 class="page-title">${layout.t("overview.title")}</h1>
    <p class="text-help">${layout.t("overview.lead")}</p>
</div>
@template.overview.status(layout = layout, overview = overview)
`)
