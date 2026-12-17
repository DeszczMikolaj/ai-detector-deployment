@import detector.admin.web.ui.LayoutContext
@param LayoutContext layout
@param String applicationName
@template.layout.page(layout = layout, title = layout.t("status.title"), content = @`
<h1 class="page-title">${applicationName}</h1>
<p class="text-help">${layout.t("status.lead")}</p>
`)
