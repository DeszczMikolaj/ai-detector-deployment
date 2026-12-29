@import detector.admin.web.ui.LayoutContext
@import detector.admin.application.view.RunStatusView
@import detector.admin.web.runs.RunCommandForm
@param LayoutContext layout
@param RunStatusView run
@param RunCommandForm cancel
@template.layout.page(layout = layout, title = layout.t("runs.run.title", run.id()), content = @`
<div class="flex flex-wrap items-end gap-4">
    <div>
        <p class="micro-label">${layout.t("runs.label")}</p>
        <h1 class="page-title">${layout.t("runs.run.title", run.id())}</h1>
        <p class="text-help">${layout.t("runs.run.lead")}</p>
    </div>
    @if(!run.terminal())
    <div class="ml-auto">
        <a class="btn btn--danger" href="/admin/runs/${run.id()}/cancel/confirm" data-dialog-open="cancel-dialog">${layout.t("runs.cancel.open")}</a>
    </div>
    @endif
</div>
@template.runs.status(layout = layout, run = run)
<p><a href="/admin/runs/${run.id()}/jobs">${layout.t("runs.jobs.open")}</a></p>
@if(!run.terminal())
@template.runs.commandDialog(layout = layout, form = cancel)
@endif
`)
