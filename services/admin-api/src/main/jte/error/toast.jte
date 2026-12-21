@import detector.admin.web.ui.LayoutContext
@import detector.admin.web.error.ErrorView
@param LayoutContext layout
@param ErrorView error
<div class="toast ${error.status() >= 500 ? "toast--danger" : "toast--warn"}" role="alert">
    <span class="toast__symbol" aria-hidden="true">${error.status() >= 500 ? "✗" : "⚠"}</span>
    <div>
        <p><strong>${error.title()}</strong> ${error.message()}</p>
        @for(var d : error.details())
        <p>${d}</p>
        @endfor
        @if(error.requestId() != null)
        <p class="text-help">${layout.t("error.requestId")} <code>${error.requestId()}</code></p>
        @endif
    </div>
</div>
