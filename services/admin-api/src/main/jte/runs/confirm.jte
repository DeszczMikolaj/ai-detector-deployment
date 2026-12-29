@import detector.admin.web.ui.LayoutContext
@import detector.admin.web.runs.RunCommandForm
@param LayoutContext layout
@param RunCommandForm form
@template.layout.page(layout = layout, title = layout.t("runs." + form.action() + ".title", form.runId()), content = @`
<div>
    <p class="micro-label"><a href="/admin/runs/${form.runId()}">${layout.t("runs.run.title", form.runId())}</a></p>
    <h1 class="page-title">${layout.t("runs." + form.action() + ".title", form.runId())}</h1>
</div>
<section class="panel" aria-label="${layout.t("runs." + form.action() + ".title", form.runId())}">
    @template.runs.commandForm(layout = layout, form = form, inDialog = false)
</section>
`)
