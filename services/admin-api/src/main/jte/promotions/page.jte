@import detector.admin.web.ui.LayoutContext
@import detector.admin.application.view.PromotionStatusView
@import java.time.Duration
@param LayoutContext layout
@param PromotionStatusView promotion
@param Duration elapsed
@template.layout.page(layout = layout, title = layout.t("promotion.title." + promotion.kind().name(), promotion.toVersion()), content = @`
<div>
    <p class="micro-label"><a href="/admin/models">${layout.t("models.title")}</a></p>
    <h1 class="page-title">${layout.t("promotion.title." + promotion.kind().name(), promotion.toVersion())}</h1>
    <p class="text-help">${layout.t("promotion.lead")}</p>
</div>
@template.promotions.status(layout = layout, promotion = promotion, elapsed = elapsed)
<section class="panel" aria-labelledby="procedure-title">
    <h2 class="section-title" id="procedure-title">${layout.t("promotion.procedure.title")}</h2>
    <p class="text-help">${layout.t("promotion.procedure.lead")}</p>
    <ol class="grid gap-1 text-sm">
        <li>${layout.t("promotion.procedure.step1")}</li>
        <li>${layout.t("promotion.procedure.step2")}</li>
        <li>${layout.t("promotion.procedure.step3")}</li>
    </ol>
</section>
`)
