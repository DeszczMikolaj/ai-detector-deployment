@import detector.admin.web.ui.LayoutContext
@import detector.admin.web.audit.AuditView
@param LayoutContext layout
@param AuditView audit
@template.layout.page(layout = layout, title = layout.t("audit.title"), content = @`
<div>
    <p class="micro-label">${layout.t("audit.label")}</p>
    <h1 class="page-title">${layout.t("audit.title")}</h1>
    <p class="text-help">${layout.t("audit.lead")}</p>
</div>
@template.audit.section(layout = layout, audit = audit)
`)
