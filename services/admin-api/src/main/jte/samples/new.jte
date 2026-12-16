@import detector.admin.web.ui.LayoutContext
@import detector.admin.web.samples.SampleForm
@param LayoutContext layout
@param SampleForm form
@template.layout.page(layout = layout, title = layout.t("samples.new.title"), content = @`
<div>
    <p class="micro-label"><a href="/admin/samples">${layout.t("samples.title")}</a></p>
    <h1 class="page-title">${layout.t("samples.new.title")}</h1>
    <p class="text-help">${layout.t("samples.new.lead")}</p>
</div>
<section class="panel" aria-label="${layout.t("samples.new.title")}">
    @template.samples.form(layout = layout, form = form)
</section>
`)
