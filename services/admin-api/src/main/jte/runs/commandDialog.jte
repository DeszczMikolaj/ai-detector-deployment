@import detector.admin.web.ui.LayoutContext
@import detector.admin.web.runs.RunCommandForm
@param LayoutContext layout
@param RunCommandForm form
<dialog class="dialog" id="${form.dialogId()}" aria-labelledby="${form.dialogId()}-title">
    <div class="dialog__header"><h2 class="dialog__title" id="${form.dialogId()}-title">${layout.t("runs." + form.action() + ".title", form.runId())}</h2></div>
    <div class="dialog__body">
        @template.runs.commandForm(layout = layout, form = form, inDialog = true)
    </div>
</dialog>
