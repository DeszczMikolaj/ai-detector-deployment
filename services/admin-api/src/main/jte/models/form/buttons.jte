@import detector.admin.web.ui.LayoutContext
@import detector.admin.web.models.ActionForm
@param LayoutContext layout
@param ActionForm form
@param boolean inDialog
@param String primaryClass
<div class="dialog__actions flex flex-wrap gap-2">
    <button class="${primaryClass}" type="submit">${layout.t("action." + form.action() + ".submit", form.version())}</button>
    @if(inDialog)
    <%-- Przywrócenie nie ma pola do wypełnienia: fokus startuje na „Anuluj”, żeby Enter niczego nie przełączał. --%>
    <button class="btn btn--secondary" type="button" data-dialog-close
            autofocus="${form.action().equals(ActionForm.ROLLBACK)}">${layout.t("action.cancel")}</button>
    @else
    <a class="btn btn--secondary" href="/admin/models/${form.version()}">${layout.t("action.cancel")}</a>
    @endif
</div>
