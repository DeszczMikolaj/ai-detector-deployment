@import detector.admin.web.ui.LayoutContext
@import detector.admin.web.runs.RunFormState
@import detector.admin.application.view.NewRunForm
@param LayoutContext layout
@param NewRunForm form
@param RunFormState state
@template.layout.page(layout = layout, title = layout.t("runs.new.title"), content = @`
<div>
    <p class="micro-label">${layout.t("runs.label")}</p>
    <h1 class="page-title">${layout.t("runs.new.title")}</h1>
    <p class="text-help">${layout.t("runs.new.lead")}</p>
</div>
<section class="panel" aria-label="${layout.t("runs.new.title")}">
    @template.runs.form(layout = layout, form = form, state = state)
</section>
`)
