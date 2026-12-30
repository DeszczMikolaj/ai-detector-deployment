@import detector.admin.web.ui.LayoutContext
@import detector.admin.web.models.ActionForm
@import detector.admin.web.models.RejectReasons
@param LayoutContext layout
@param ActionForm form
@param boolean inDialog
!{var reasonError = form.error("reasonCode");}
!{var descriptionError = form.error("description");}
!{var selected = form.value("reasonCode");}
<form id="${form.formId()}" class="grid gap-4" method="post" action="${form.postUrl()}"
      hx-post="${form.postUrl()}" hx-target="this" hx-swap="outerHTML" hx-disabled-elt="find button[type=submit]">
    @template.models.form.hidden(layout = layout, form = form)
    <p>${layout.t("action.reject.lead", form.version())}</p>
    <div class="field">
        <label class="field__label" for="${form.formId()}-reasonCode">${layout.t("action.reject.reasonLabel")}</label>
        <select class="field__input" id="${form.formId()}-reasonCode" name="reasonCode" required
                aria-invalid="${reasonError != null ? "true" : null}"
                aria-describedby="${reasonError != null ? form.formId() + "-reasonCode-error" : null}">
            <option value="">${layout.t("action.reject.reasonChoose")}</option>
            @for(var code : RejectReasons.codes())
            <option value="${code}" selected="${code.equals(selected)}">${layout.t("reject.reason." + code)}</option>
            @endfor
        </select>
        @if(reasonError != null)
        <p class="field__error" id="${form.formId()}-reasonCode-error"><span aria-hidden="true">✗ </span>${reasonError}</p>
        @endif
    </div>
    <div class="field">
        <label class="field__label" for="${form.formId()}-description">${layout.t("action.reject.descriptionLabel")}</label>
        <textarea class="field__input" id="${form.formId()}-description" name="description" rows="4"
                  maxlength="${RejectReasons.DESCRIPTION_MAX_LENGTH}"
                  aria-invalid="${descriptionError != null ? "true" : null}"
                  aria-describedby="${form.formId()}-description-hint${descriptionError != null ? " " + form.formId() + "-description-error" : ""}">${form.value("description")}</textarea>
        <p class="field__hint" id="${form.formId()}-description-hint">${layout.t("action.reject.descriptionHint", RejectReasons.DESCRIPTION_MAX_LENGTH)}</p>
        @if(descriptionError != null)
        <p class="field__error" id="${form.formId()}-description-error"><span aria-hidden="true">✗ </span>${descriptionError}</p>
        @endif
    </div>
    @template.models.form.buttons(layout = layout, form = form, inDialog = inDialog, primaryClass = "btn btn--danger")
</form>
