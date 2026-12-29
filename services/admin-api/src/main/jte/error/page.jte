@import detector.admin.web.ui.LayoutContext
@import detector.admin.web.error.ErrorView
@param LayoutContext layout
@param ErrorView error
@template.layout.page(layout = layout, title = error.title(), content = @`
<section class="panel panel--emphasis" aria-labelledby="error-title">
    <div class="panel__header"><span class="panel__label">${layout.t("error.label", error.status())}</span></div>
    <h1 class="page-title" id="error-title"><span aria-hidden="true">✗ </span>${error.title()}</h1>
    <p>${error.message()}</p>
    @if(!error.details().isEmpty())
    <ul>
        @for(var d : error.details())
        <li>${d}</li>
        @endfor
    </ul>
    @endif
    @if(error.requestId() != null)
    <p class="text-help">${layout.t("error.requestId")} <code>${error.requestId()}</code></p>
    @endif
    <p><a href="/admin">${layout.t("error.back")}</a></p>
</section>
`)
