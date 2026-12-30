@import detector.admin.web.ui.LayoutContext
@import detector.admin.web.samples.SampleForm
@import detector.admin.application.port.NewSample
@param LayoutContext layout
@param SampleForm form
<form id="sample-form" class="grid gap-4" method="post" action="/admin/samples" hx-post="/admin/samples"
      hx-target="this" hx-swap="outerHTML" hx-disabled-elt="find button[type=submit]">
    @if(layout.csrf().isPresent())
    <input type="hidden" name="${layout.csrf().get().parameterName()}" value="${layout.csrf().get().token()}">
    @endif
    @if(form.formError() != null)
    <p class="field__error" role="alert"><span aria-hidden="true">✗ </span>${form.formError()}</p>
    @endif
    !{var textError = form.error("text");}
    <div class="field">
        <label class="field__label" for="sample-text">${layout.t("samples.new.text")}</label>
        <textarea class="field__input" id="sample-text" name="text" rows="12" required
                  maxlength="${NewSample.MAX_TEXT_CHARS}" spellcheck="false"
                  aria-invalid="${textError != null ? "true" : null}"
                  aria-describedby="sample-text-hint${textError != null ? " sample-text-error" : ""}">${form.value("text")}</textarea>
        <p class="field__hint" id="sample-text-hint">${layout.t("samples.new.textHint", NewSample.MAX_TEXT_CHARS)}</p>
        @if(textError != null)
        <p class="field__error" id="sample-text-error"><span aria-hidden="true">✗ </span>${textError}
            @if(form.duplicateHref() != null) <a href="${form.duplicateHref()}">${layout.t("samples.new.openDuplicate")}</a>@endif
        </p>
        @endif
    </div>
    <div class="grid gap-4 md:grid-cols-2">
        @for(var f : new String[] {"domain", "license", "sourceRef", "note"})
        !{var error = form.error(f);}
        <div class="field">
            <label class="field__label" for="sample-${f}">${layout.t("samples.new." + f)}</label>
            <input class="field__input" id="sample-${f}" name="${f}" value="${form.value(f)}"
                   maxlength="${NewSample.MAX_FIELD_CHARS}" autocomplete="off" spellcheck="false"
                   aria-invalid="${error != null ? "true" : null}"
                   aria-describedby="sample-${f}-hint${error != null ? " sample-" + f + "-error" : ""}">
            <p class="field__hint" id="sample-${f}-hint">${layout.t("samples.new." + f + "Hint")}</p>
            @if(error != null)
            <p class="field__error" id="sample-${f}-error"><span aria-hidden="true">✗ </span>${error}</p>
            @endif
        </div>
        @endfor
    </div>
    <div class="flex gap-2">
        <button class="btn" type="submit">${layout.t("samples.new.submit")}</button>
        <a class="btn btn--secondary" href="/admin/samples">${layout.t("action.cancel")}</a>
    </div>
</form>
