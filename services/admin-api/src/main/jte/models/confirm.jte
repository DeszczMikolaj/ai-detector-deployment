@import detector.admin.web.ui.LayoutContext
@import detector.admin.web.models.ActionForm
@param LayoutContext layout
@param ActionForm form
@template.layout.page(layout = layout, title = layout.t("action." + form.action() + ".title", form.version()), content = @`
<div>
    <p class="micro-label"><a href="/admin/models/${form.version()}">${layout.t("model.title", form.version())}</a></p>
    <h1 class="page-title">${layout.t("action." + form.action() + ".title", form.version())}</h1>
</div>
<section class="panel" aria-label="${layout.t("action." + form.action() + ".title", form.version())}">
    @if(form.action().equals(ActionForm.PROMOTE))
    @template.models.form.promote(layout = layout, form = form, inDialog = false)
    @elseif(form.action().equals(ActionForm.ROLLBACK))
    @template.models.form.rollback(layout = layout, form = form, inDialog = false)
    @else
    @template.models.form.reject(layout = layout, form = form, inDialog = false)
    @endif
</section>
`)
