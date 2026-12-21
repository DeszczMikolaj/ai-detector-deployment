@import detector.admin.web.ui.LayoutContext
@import detector.admin.application.view.RunStatusView
@import detector.admin.application.view.RunStatus
@import detector.admin.application.view.StepState
@import static detector.admin.web.ui.Formats.*
@param LayoutContext layout
@param RunStatusView run
!{var running = !run.terminal();}
<section id="run-status" class="panel grid gap-4" aria-labelledby="run-status-title" data-status="${run.status().name()}"
         hx-get="${running ? "/admin/runs/" + run.id() + "/fragments/status?v=" + run.version() : null}"
         hx-trigger="${running ? "every 3s" : null}" hx-target="${running ? "this" : null}"
         hx-swap="${running ? "outerHTML" : null}">
    <h2 class="section-title" id="run-status-title">
        <span class="badge ${run.status() == RunStatus.FAILED || run.status() == RunStatus.CANCELLED ? "badge--danger" : run.terminal() ? "badge--ok" : "badge--running"}"><span class="badge__symbol" aria-hidden="true">${run.status() == RunStatus.FAILED || run.status() == RunStatus.CANCELLED ? "✗" : run.terminal() ? "✓" : "●"}</span>${layout.stateLabel("run.status.", run.status().name())}</span>
    </h2>
    @if(run.failure().isPresent())
    <p class="field__error" role="alert"><span aria-hidden="true">✗ </span>${run.failure().get()}</p>
    @endif
    @if(run.status() == RunStatus.AWAITING_DECISION)
    <p role="status">${layout.t("runs.run.awaitingDecision")} <a href="/admin/models">${layout.t("runs.run.openModels")}</a></p>
    @endif
    <ol class="grid gap-2" aria-label="${layout.t("runs.run.steps")}">
        @for(var s : run.steps())
        <li class="grid gap-1" data-step="${s.code().name()}" aria-current="${s.state() == StepState.RUNNING ? "step" : null}">
            <p>
                <span class="badge ${s.state() == StepState.DONE ? "badge--ok" : s.state() == StepState.FAILED ? "badge--danger" : s.state() == StepState.RUNNING ? "badge--running" : "badge--neutral"}"><span class="badge__symbol" aria-hidden="true">${layout.stateLabel("runs.step.symbol.", s.state().name())}</span>${layout.stateLabel("runs.step.", s.state().name())}</span>
                ${s.label()}
                @if(s.startedAt() != null)<span class="text-help"><time datetime="${isoDateTime(s.startedAt())}">${dateTime(s.startedAt())}</time>@if(s.finishedAt() != null) – <time datetime="${isoDateTime(s.finishedAt())}">${dateTime(s.finishedAt())}</time>@endif</span>@endif
            </p>
            @if(s.progressDone() != null && s.progressTotal() != null && s.progressTotal() > 0)
            <p class="flex items-center gap-2 text-sm">
                <progress class="progress" max="${s.progressTotal()}" value="${Math.min(s.progressDone(), s.progressTotal())}"
                          aria-label="${layout.t("runs.step.progress", s.label())}">${s.progressDone()}</progress>
                <span class="num">${integer(s.progressDone())} / ${integer(s.progressTotal())}</span>
            </p>
            @endif
        </li>
        @endfor
    </ol>
    <dl class="grid grid-cols-2 gap-x-4 gap-y-1 text-sm md:grid-cols-4">
        <dt>${layout.t("runs.run.generator")}</dt><dd><code>${run.generator()}</code></dd>
        <dt>${layout.t("runs.run.mode")}</dt><dd>${run.mode()} · ${layout.t("sample.template", run.templateVersion())}</dd>
        <dt>${layout.t("runs.run.queue")}</dt><dd>${run.queue()}</dd>
        <dt>${layout.t("runs.run.created")}</dt>
        <dd><time datetime="${isoDateTime(run.createdAt())}">${dateTime(run.createdAt())}</time>@if(run.createdBy() != null) · ${run.createdBy()}@endif</dd>
    </dl>
</section>
