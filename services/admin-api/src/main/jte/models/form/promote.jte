@import detector.admin.web.ui.LayoutContext
@import detector.admin.web.models.ActionForm
@param LayoutContext layout
@param ActionForm form
@param boolean inDialog
!{var error = form.error("confirmVersion");}
<form id="${form.formId()}" class="grid gap-4" method="post" action="${form.postUrl()}"
      hx-post="${form.postUrl()}" hx-target="this" hx-swap="outerHTML" hx-disabled-elt="find button[type=submit]">
    @template.models.form.hidden(layout = layout, form = form)
    <input type="hidden" name="expectedChampion" value="${form.expectedChampion()}">
    <p>
        @if(form.expectedChampion() != null)
        ${layout.t("action.promote.lead", form.version(), form.expectedChampion())}
        @else
        ${layout.t("action.promote.leadNoChampion", form.version())}
        @endif
    </p>
    <p class="text-help">${layout.t("action.promote.procedure")}</p>
    <div class="field">
        <label class="field__label" for="${form.formId()}-confirmVersion">${layout.t("action.promote.confirmLabel", form.version())}</label>
        <input class="field__input" id="${form.formId()}-confirmVersion" name="confirmVersion"
               value="${form.value("confirmVersion")}" autocomplete="off" autocapitalize="none" spellcheck="false"
               required maxlength="20"
               aria-invalid="${error != null ? "true" : null}"
               aria-describedby="${form.formId()}-confirmVersion-hint${error != null ? " " + form.formId() + "-confirmVersion-error" : ""}">
        <p class="field__hint" id="${form.formId()}-confirmVersion-hint">${layout.t("action.promote.confirmHint")}</p>
        @if(error != null)
        <p class="field__error" id="${form.formId()}-confirmVersion-error"><span aria-hidden="true">✗ </span>${error}</p>
        @endif
    </div>
    @template.models.form.buttons(layout = layout, form = form, inDialog = inDialog, primaryClass = "btn")
</form>
