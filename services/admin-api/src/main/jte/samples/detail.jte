@import detector.admin.web.ui.LayoutContext
@import detector.admin.web.samples.SampleForm
@import detector.admin.application.view.SampleDetail
@import detector.admin.application.view.RejectionReason
@import java.util.List
@param LayoutContext layout
@param SampleDetail detail
@param SampleForm form
@param List<RejectionReason> reasons
@param String done = null
@template.layout.page(layout = layout, title = layout.t("sample.title", detail.row().id()), content = @`
<div>
    <p class="micro-label"><a href="/admin/samples">${layout.t("samples.title")}</a></p>
    <h1 class="page-title">${layout.t("sample.title", detail.row().id())}</h1>
</div>
<section class="panel" aria-labelledby="sample-detail-title">
    @template.samples.drawer(layout = layout, detail = detail, form = form, reasons = reasons, done = done)
</section>
`)
