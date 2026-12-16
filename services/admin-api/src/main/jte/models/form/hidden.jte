@import detector.admin.web.ui.LayoutContext
@import detector.admin.web.models.ActionForm
@param LayoutContext layout
@param ActionForm form
@if(layout.csrf().isPresent())
<input type="hidden" name="${layout.csrf().get().parameterName()}" value="${layout.csrf().get().token()}">
@endif
<input type="hidden" name="idempotencyKey" value="${form.idempotencyKey()}">
@if(form.formError() != null)
<p class="field__error" role="alert"><span aria-hidden="true">✗ </span>${form.formError()}</p>
@endif
