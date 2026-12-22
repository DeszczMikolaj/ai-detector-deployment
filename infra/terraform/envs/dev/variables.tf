variable "region" {
  description = "Region projektu — jedyny dozwolony w new AWS experience (ADR-0008)."
  type        = string
  default     = "eu-north-1"
}

variable "project" {
  description = "Prefiks nazw i wartość tagu Project."
  type        = string
  default     = "ai-text-detector"
}

# --- Inference (ADR-0004, ADR-0012) ---

variable "inference_image_tag" {
  description = <<-EOT
    Tag obrazu Lambdy w ECR (np. krótki SHA commita). Dopóki null, Lambda i API Gateway
    nie są tworzone — najpierw powstaje samo repozytorium ECR, do którego wypychamy obraz.
    Obraz ustawiany tylko przy tworzeniu funkcji; później zmienia go procedura wydania (ADR-0023).
    Zmienna musi być podana przy każdym planie — null oznaczałby usunięcie Lambdy.
  EOT
  type        = string
  default     = null
}

variable "inference_model_version" {
  description = <<-EOT
    Wersja modelu championa w buckecie artefaktów (prefiks models/<wersja>/) — ADR-0012.
    Używana tylko przy tworzeniu funkcji; później model zmienia promocja w admin-api (ADR-0023).
  EOT
  type        = string
  default     = "v1"
}

variable "inference_shap_method" {
  description = "Metoda wyjaśnienia wyniku (ADR-0016): exact = TreeSHAP, approx = Saabas (~5× szybsza, mniej wiarygodna)."
  type        = string
  default     = "exact"

  validation {
    condition     = contains(["exact", "approx"], var.inference_shap_method)
    error_message = "inference_shap_method musi mieć wartość exact albo approx."
  }
}

variable "inference_memory_mb" {
  description = "Pamięć Lambdy (MB). Moc CPU rośnie proporcjonalnie do pamięci. Do dostrojenia po pomiarach."
  type        = number
  default     = 3008
}

variable "inference_timeout_s" {
  description = <<-EOT
    Maksymalny czas jednego wywołania (s). Klient i tak czeka maks. 29 s (limit API Gateway), ale dłuższy
    timeout pozwala dokończyć powtórzony init po timeoucie fazy init (pierwszy start nowego obrazu: ~34 s)
    — środowisko staje się ciepłe zamiast ginąć w pętli. Spike 2026-11-03, pomiar 2.
  EOT
  type        = number
  default     = 60
}

variable "inference_max_text_chars" {
  description = "Twardy limit długości tekstu wejściowego (ochrona przed DoS — ADR-0002)."
  type        = number
  default     = 20000
}

variable "api_throttle_rate" {
  description = "Średni limit zapytań/s dla całego API — globalny pułap ponad limitem per IP w Workerze (ADR-0022 pkt 6)."
  type        = number
  default     = 5
}

variable "api_throttle_burst" {
  description = "Chwilowy szczyt zapytań ponad średni limit (ADR-0022 pkt 6)."
  type        = number
  default     = 10
}

variable "log_retention_days" {
  description = "Retencja logów CloudWatch."
  type        = number
  default     = 14
}

# --- Artefakty ML (ADR-0012, ADR-0014) ---

variable "artifacts_noncurrent_retention_days" {
  description = "Ile dni trzymamy poprzednie wersje nadpisanych lub usuniętych artefaktów w S3."
  type        = number
  default     = 90
}

variable "artifacts_allow_delete" {
  description = <<-EOT
    Wyjątek awaryjny (break-glass): true zdejmuje z polityki bucketa artefaktów zakaz usuwania w models/,
    datasets/ i llm/ (np. usunięcie modelu wgranego przez pomyłkę). Tylko przez świadomy PR i apply;
    po operacji wrócić do false. Zakazu nadpisywania models/ nie zdejmuje.
  EOT
  type        = bool
  default     = false
}

# --- AWS Batch: ścieżka administracyjna (ADR-0010) ---

variable "batch_max_vcpus" {
  description = <<-EOT
    Maksymalna łączna liczba vCPU workerów w każdym compute environmencie — „pojemność jako konfiguracja”
    (ADR-0010, pkt 6). Musi mieścić się w quotach EC2 (Standard On-Demand i Spot: 40 vCPU w eu-north-1).
  EOT
  type        = number
  default     = 16

  validation {
    condition     = var.batch_max_vcpus >= 0 && var.batch_max_vcpus <= 40
    error_message = "batch_max_vcpus musi być w zakresie 0–40 (quota konta)."
  }
}

variable "batch_instance_types" {
  description = <<-EOT
    Typy lub rodziny instancji. Generacja na CPU jest ograniczona przepustowością RAM (ADR-0010) — nowsze rodziny
    z szybką pamięcią. Kilka rodzin zwiększa szansę na pojemność Spot. Tylko rodziny dostępne w AWS Batch
    w eu-north-1 (m6a nie jest — CreateComputeEnvironment zwraca listę dozwolonych typów).
  EOT
  type        = list(string)
  default     = ["m7i", "m7a", "m6i", "c7i"]
}

variable "batch_runnable_timeout_s" {
  description = "Po ilu sekundach zadanie zablokowane w RUNNABLE (brak pojemności, błędna konfiguracja) jest anulowane (ADR-0010, pkt 5)."
  type        = number
  default     = 900
}

variable "worker_image_tag" {
  description = <<-EOT
    Tag obrazu workera pipeline'u w ECR (ai-text-detector/worker). Dopóki null, definicje zadań Batch nie są
    tworzone — najpierw powstaje repozytorium, do którego CI wypycha obraz (#39). W CI ustalany z aktywnej
    definicji zadania albo z nowego buildu.
  EOT
  type        = string
  default     = null
}

variable "batch_root_volume_gb" {
  description = "Dysk instancji Batch (GB): obrazy Dockera, wagi LLM (~7 GB na model) i pliki robocze etapów."
  type        = number
  default     = 50
}

variable "batch_train_timeout_s" {
  description = "Limit czasu etapu TRAIN (s). WF-P-13 / U-12 — do korekty po pomiarach."
  type        = number
  default     = 3600
}

variable "batch_evaluate_timeout_s" {
  description = "Limit czasu etapu EVALUATE (s). WF-P-13 / U-12 — do korekty po pomiarach."
  type        = number
  default     = 3600
}

variable "generator_image_tag" {
  description = <<-EOT
    Tag obrazu GENERATE z llama.cpp w ECR (ai-text-detector/generator, #44). Dopóki null, definicja zadania
    generate używa obrazu workera. W CI ustalany z aktywnej definicji zadania generate albo z nowego buildu.
  EOT
  type        = string
  default     = null
}

variable "admin_api_image_tag" {
  description = <<-EOT
    Tag obrazu admin-api w ECR (ai-text-detector/admin-api, #45). Dopóki null, nie ma instancji panelu,
    wolumenu danych ani parametrów SSM. W CI ustalany z parametru /ai-text-detector/admin/api-image albo z buildu.
  EOT
  type        = string
  default     = null
}

variable "admin_instance_type" {
  description = "Typ instancji panelu administratora (ADR-0024: t3.medium na żądanie)."
  type        = string
  default     = "t3.medium"
}

variable "admin_availability_zone" {
  description = "Strefa instancji panelu i wolumenu danych (muszą być w tej samej strefie)."
  type        = string
  default     = "eu-north-1a"
}

variable "admin_data_volume_gb" {
  description = "Rozmiar wolumenu EBS z danymi PostgreSQL (GB). Można tylko zwiększać."
  type        = number
  default     = 20
}

variable "docker_compose_version" {
  description = "Wersja Docker Compose instalowana na instancji panelu (wydanie z github.com/docker/compose)."
  type        = string
  default     = "v5.7.1"
}

variable "backups_retention_days" {
  description = "Po ilu dniach wygasają kopie bazy panelu w backups/ (U-28)."
  type        = number
  default     = 30
}

