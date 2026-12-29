@import detector.admin.web.ui.LayoutContext
@import detector.admin.web.runs.RunCommandForm
@param LayoutContext layout
@param RunCommandForm form
@param boolean inDialog
<form id="${form.formId()}" class="grid gap-4" method="post" action="${form.postUrl()}"
      hx-post="${form.postUrl()}" hx-target="this" hx-swap="outerHTML" hx-disabled-elt="find button[type=submit]">
    @if(layout.csrf().isPresent())
    <input type="hidden" name="${layout.csrf().get().parameterName()}" value="${layout.csrf().get().token()}">
    @endif
    @if(form.formError() != null)
    <p class="field__error" role="alert"><span aria-hidden="true">✗ </span>${form.formError()}</p>
    @endif
    <p>${layout.t("runs." + form.action() + ".lead")}</p>
    <div class="dialog__actions flex-wrap px-0 pb-0">
        <button class="btn ${form.danger() ? "btn--danger" : ""}" type="submit">${layout.t("runs." + form.action() + ".submit")}</button>
        @if(inDialog)
        <button class="btn btn--secondary" type="button" data-dialog-close autofocus>${layout.t("action.cancel")}</button>
        @else
        <a class="btn btn--secondary" href="${form.backUrl()}">${layout.t("runs.confirm.back")}</a>
        @endif
    </div>
</form>
