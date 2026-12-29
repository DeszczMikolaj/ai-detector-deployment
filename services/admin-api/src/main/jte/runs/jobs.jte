@import detector.admin.web.ui.LayoutContext
@import detector.admin.web.runs.JobsView
@import detector.admin.web.runs.RunCommandForm
@param LayoutContext layout
@param JobsView view
@param RunCommandForm retry
@template.layout.page(layout = layout, title = layout.t("runs.jobs.title", view.runId()), content = @`
<div>
    <p class="micro-label"><a href="/admin/runs/${view.runId()}">${layout.t("runs.run.title", view.runId())}</a></p>
    <h1 class="page-title">${layout.t("runs.jobs.title", view.runId())}</h1>
    <p class="text-help">${layout.t("runs.jobs.lead")}</p>
</div>
@template.runs.jobsTable(layout = layout, view = view)
<%-- Okno jest poza odświeżanym fragmentem, więc polling nie zamyka go w trakcie potwierdzania. --%>
@if(retry != null && !view.terminal())
@template.runs.commandDialog(layout = layout, form = retry)
@endif
`)
