@import detector.admin.web.ui.LayoutContext
@import detector.admin.web.runs.RunFormState
@import detector.admin.application.view.NewRunForm
@import static detector.admin.web.ui.Formats.*
@param LayoutContext layout
@param NewRunForm form
@param RunFormState state
<form id="run-form" class="grid gap-6" method="post" action="/admin/runs" hx-post="/admin/runs" hx-target="this"
      hx-swap="outerHTML" hx-disabled-elt="find button[type=submit]">
    @if(layout.csrf().isPresent())
    <input type="hidden" name="${layout.csrf().get().parameterName()}" value="${layout.csrf().get().token()}">
    @endif
    <input type="hidden" name="idempotencyKey" value="${state.idempotencyKey()}">
    @if(state.formError() != null)
    <p class="field__error" role="alert"><span aria-hidden="true">✗ </span>${state.formError()}</p>
    @endif

    <section aria-labelledby="run-preconditions-title" class="grid gap-2">
        <h2 class="section-title" id="run-preconditions-title">${layout.t("runs.new.preconditions")}</h2>
        <ul class="grid gap-1" id="run-preconditions">
            @for(var p : form.preconditions())
            <li data-precondition="${p.code()}">
                <span class="badge ${p.met() ? "badge--ok" : "badge--danger"}"><span class="badge__symbol" aria-hidden="true">${p.met() ? "✓" : "✗"}</span>${layout.t(p.met() ? "runs.precondition.met" : "runs.precondition.unmet")}</span>
                ${p.label()}@if(p.detail() != null) <span class="text-help">(${p.detail()})</span>@endif
            </li>
            @endfor
        </ul>
        <p class="text-sm">${layout.t("runs.new.samples", integer(form.samplesToUse()), integer(form.chunkSize()))}</p>
        @if(form.estimate() != null)<p class="text-help">${layout.t("runs.new.estimate", form.estimate())}</p>@endif
    </section>

    !{var generatorError = state.error("generatorId");}
    <fieldset class="grid gap-2" aria-describedby="${generatorError != null ? "run-generator-error" : null}">
        <legend class="section-title">${layout.t("runs.new.generator")}</legend>
        @if(form.generators().isEmpty())
        <p class="field__error"><span aria-hidden="true">✗ </span>${layout.t("runs.new.noGenerators")}</p>
        @endif
        @for(var g : form.generators())
        <label class="flex items-baseline gap-2">
            <input type="radio" name="generatorId" value="${g.id()}" required
                   checked="${String.valueOf(g.id()).equals(state.value("generatorId")) || (state.value("generatorId").isEmpty() && form.generators().size() == 1)}">
            <span><code>${g.family()}-${g.version()}</code> · ${g.quantization()} · ${bytes(g.sizeBytes())} · ${g.license()}</span>
        </label>
        @endfor
        @if(generatorError != null)
        <p class="field__error" id="run-generator-error"><span aria-hidden="true">✗ </span>${generatorError}</p>
        @endif
    </fieldset>

    !{var templateError = state.error("template");}
    <div class="field">
        <label class="field__label" for="run-template">${layout.t("runs.new.template")}</label>
        <select class="field__input" id="run-template" name="template" required
                aria-invalid="${templateError != null ? "true" : null}"
                aria-describedby="${templateError != null ? "run-template-error" : null}">
            <option value="">${layout.t("runs.new.templateChoose")}</option>
            @for(var t : form.templates())
            !{var value = t.id() + ":" + t.version();}
            <option value="${value}" selected="${value.equals(state.value("template"))}">${t.label()} (${t.id()} v${t.version()}, ${t.mode()}) — ${t.paramsSummary()}</option>
            @endfor
        </select>
        @if(templateError != null)
        <p class="field__error" id="run-template-error"><span aria-hidden="true">✗ </span>${templateError}</p>
        @endif
    </div>

    !{var queueError = state.error("queue");}
    !{var confirmError = state.error("confirmOnDemand");}
    <fieldset class="grid gap-2">
        <legend class="section-title">${layout.t("runs.new.queue")}</legend>
        <label class="flex items-baseline gap-2">
            <input type="radio" name="queue" value="SPOT" checked="${!"ONDEMAND".equals(state.value("queue"))}">
            <span>${layout.t("runs.queue.SPOT")} <span class="text-help">${layout.t("runs.queue.SPOT.hint")}</span></span>
        </label>
        <label class="flex items-baseline gap-2">
            <input type="radio" name="queue" value="ONDEMAND" checked="${"ONDEMAND".equals(state.value("queue"))}">
            <span>${layout.t("runs.queue.ONDEMAND")} <span class="text-help">${layout.t("runs.queue.ONDEMAND.hint")}</span></span>
        </label>
        <label class="flex items-baseline gap-2">
            <input type="checkbox" name="confirmOnDemand" value="true" id="run-confirm-ondemand"
                   checked="${"true".equals(state.value("confirmOnDemand"))}"
                   aria-invalid="${confirmError != null ? "true" : null}"
                   aria-describedby="${confirmError != null ? "run-confirm-error" : null}">
            <span>${layout.t("runs.new.confirmOnDemand")}</span>
        </label>
        @if(queueError != null)<p class="field__error"><span aria-hidden="true">✗ </span>${queueError}</p>@endif
        @if(confirmError != null)
        <p class="field__error" id="run-confirm-error"><span aria-hidden="true">✗ </span>${confirmError}</p>
        @endif
    </fieldset>

    <div class="flex flex-wrap items-center gap-2">
        <button class="btn" type="submit" disabled="${!form.canStart()}">${layout.t("runs.new.submit")}</button>
        @if(!form.canStart())<p class="text-help">${layout.t("runs.new.cannotStart")}</p>@endif
    </div>
</form>
