@import detector.admin.web.ui.LayoutContext
@import detector.admin.web.release.ReleaseRowView
@import java.util.List
@param LayoutContext layout
@param List<ReleaseRowView> rows
@param String imageTag
@param String tagError
@param String conflict
@template.layout.page(layout = layout, title = layout.t("releases.title"), content = @`
<h1 class="page-title">${layout.t("releases.title")}</h1>
<p class="text-help">${layout.t("releases.lead")}</p>
@if(conflict != null)
<p class="field__error" role="alert"><span aria-hidden="true">✗ </span>${layout.t("releases.conflict")}</p>
@endif
<div class="grid gap-6 md:grid-cols-2">
    <section class="panel grid gap-4" aria-labelledby="release-code-title">
        <div class="panel__header"><span class="panel__label">${layout.t("releases.code.label")}</span></div>
        <h2 class="section-title" id="release-code-title">${layout.t("releases.code.title")}</h2>
        <form method="post" action="/admin/releases/code" class="grid gap-4">
            @if(layout.csrf().isPresent())
            <input type="hidden" name="${layout.csrf().get().parameterName()}" value="${layout.csrf().get().token()}">
            @endif
            <div class="field">
                <label class="field__label" for="imageTag">${layout.t("releases.code.tag")}</label>
                <input class="field__input" id="imageTag" name="imageTag" type="text" value="${imageTag}"
                       autocomplete="off" autocapitalize="none" spellcheck="false" required maxlength="40"
                       pattern="[0-9a-f]{7,40}" aria-describedby="imageTag-hint${tagError != null ? " imageTag-error" : ""}"
                       aria-invalid="${tagError != null ? "true" : null}">
                <p class="field__hint" id="imageTag-hint">${layout.t("releases.code.hint")}</p>
                @if(tagError != null)
                <p class="field__error" id="imageTag-error"><span aria-hidden="true">✗ </span>${layout.t("releases.error.imageTag." + tagError)}</p>
                @endif
            </div>
            <button class="btn" type="submit">${layout.t("releases.code.submit")}</button>
        </form>
    </section>
    <section class="panel grid gap-4" aria-labelledby="release-config-title">
        <div class="panel__header"><span class="panel__label">${layout.t("releases.config.label")}</span></div>
        <h2 class="section-title" id="release-config-title">${layout.t("releases.config.title")}</h2>
        <p class="text-help">${layout.t("releases.config.lead")}</p>
        <form method="post" action="/admin/releases/config" class="grid gap-4">
            @if(layout.csrf().isPresent())
            <input type="hidden" name="${layout.csrf().get().parameterName()}" value="${layout.csrf().get().token()}">
            @endif
            <button class="btn btn--secondary" type="submit">${layout.t("releases.config.submit")}</button>
        </form>
    </section>
</div>
@template.releases.table(layout = layout, rows = rows)
`)
