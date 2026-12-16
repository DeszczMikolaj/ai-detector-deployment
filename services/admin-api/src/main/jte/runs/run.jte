@import detector.admin.web.ui.LayoutContext
@import detector.admin.application.view.RunStatusView
@param LayoutContext layout
@param RunStatusView run
@template.layout.page(layout = layout, title = layout.t("runs.run.title", run.id()), content = @`
<div class="flex flex-wrap items-end gap-4">
    <div>
        <p class="micro-label">${layout.t("runs.label")}</p>
        <h1 class="page-title">${layout.t("runs.run.title", run.id())}</h1>
        <p class="text-help">${layout.t("runs.run.lead")}</p>
    </div>
    @if(!run.terminal())
    <div class="ml-auto">
        <a class="btn btn--danger" href="#cancel-dialog" data-dialog-open="cancel-dialog">${layout.t("runs.cancel.open")}</a>
    </div>
    @endif
</div>
@template.runs.status(layout = layout, run = run)
@if(!run.terminal())
<dialog class="dialog" id="cancel-dialog" aria-labelledby="cancel-dialog-title">
    <div class="dialog__header"><h2 class="dialog__title" id="cancel-dialog-title">${layout.t("runs.cancel.title", run.id())}</h2></div>
    <form class="dialog__body grid gap-4" method="post" action="/admin/runs/${run.id()}/cancel"
          hx-post="/admin/runs/${run.id()}/cancel" hx-disabled-elt="find button[type=submit]">
        @if(layout.csrf().isPresent())
        <input type="hidden" name="${layout.csrf().get().parameterName()}" value="${layout.csrf().get().token()}">
        @endif
        <p>${layout.t("runs.cancel.lead")}</p>
        <div class="dialog__actions flex gap-2">
            <button class="btn btn--danger" type="submit">${layout.t("runs.cancel.submit")}</button>
            <button class="btn btn--secondary" type="button" data-dialog-close autofocus>${layout.t("action.cancel")}</button>
        </div>
    </form>
</dialog>
@endif
`)
