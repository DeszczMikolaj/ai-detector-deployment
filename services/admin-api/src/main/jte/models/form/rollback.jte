@import detector.admin.web.ui.LayoutContext
@import detector.admin.web.models.ActionForm
@import static detector.admin.web.ui.Formats.*
@param LayoutContext layout
@param ActionForm form
@param boolean inDialog
<form id="${form.formId()}" class="grid gap-4" method="post" action="${form.postUrl()}"
      hx-post="${form.postUrl()}" hx-target="this" hx-swap="outerHTML" hx-disabled-elt="find button[type=submit]">
    @template.models.form.hidden(layout = layout, form = form)
    <input type="hidden" name="target" value="${form.version()}">
    <p>${layout.t("action.rollback.lead", form.version())}</p>
    <div class="panel panel--emphasis" role="note">
        <p><span aria-hidden="true">⚠ </span><strong>${layout.t("action.rollback.warmupTitle")}</strong></p>
        <p>
            @if(form.championTo() != null)
            ${layout.t("action.rollback.warmup", form.version())}
            <time datetime="${isoDateTime(form.championTo())}">${dateTime(form.championTo())}</time>.
            @else
            ${layout.t("action.rollback.warmupNoDate", form.version())}
            @endif
            ${layout.t("action.rollback.warmupEffect")}
        </p>
    </div>
    <p class="text-help">${layout.t("action.rollback.procedure")}</p>
    @template.models.form.buttons(layout = layout, form = form, inDialog = inDialog, primaryClass = "btn")
</form>
