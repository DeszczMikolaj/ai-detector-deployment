# Architektura systemu

Diagramy w [Mermaid](https://mermaid.js.org/) — źródło jest w tym pliku, GitHub renderuje je automatycznie. Wyrenderowane obrazy trafiają do lustra w Confluence (TAI-DETEKTOR → Architektura).

Poziomy według modelu [C4](https://c4model.com/):
1. Diagram kontekstu — _do zrobienia_
2. **Diagram kontenerów** — poniżej
3. Przepływy (sekwencje): ocena tekstu, retraining — _do zrobienia_

## Diagram kontenerów

Stan na 2026-12-01 (renderowanie hybrydowe — ADR-0022, EC2 na żądanie — ADR-0024). Region AWS: eu-north-1 (ADR-0008).

```mermaid
flowchart LR
    %% ===== Aktorzy =====
    client(["👤 Klient<br/><i>anonimowy</i>"])
    admin(["🛠️ Administrator<br/><i>logowanie</i>"])

    %% ===== Cloudflare =====
    subgraph CF["Cloudflare"]
        web["<b>Worker web</b><br/>Cloudflare Workers + static assets<br/>SSR (Hono, JSX, htmx)<br/><i>panel klienta · ADR-0022</i><br/><i>limit 10 ocen / 60 s / IP</i>"]
        proxy["<b>Proxy / DNS / TLS</b><br/>admin.&lt;domena&gt;<br/><i>strona błędu: link do startu EC2</i>"]
    end

    %% ===== AWS =====
    subgraph AWS["AWS · eu-north-1"]
        subgraph INF["Ścieżka inference · ADR-0004"]
            apigw["<b>API Gateway</b><br/><i>5 żądań/s, burst 10 · bez CORS</i>"]
            lambda["<b>Lambda: inference</b><br/>container image<br/>spaCy + packages/features<br/>model XGBoost z S3 · ADR-0012<br/><i>alias: champion · X-Origin-Verify</i>"]
        end

        sqs[["<b>SQS</b><br/>logi zapytań<br/><i>bez surowego tekstu · ADR-0006</i>"]]
        eb["<b>EventBridge</b><br/>zdarzenia stanu jobów Batch"]
        sqsjobs[["<b>SQS job-events</b><br/>stany i postęp jobów<br/><i>ADR-0013</i>"]]

        subgraph EC2["EC2 t3.medium na żądanie · Docker Compose · ADR-0005 / ADR-0024"]
            caddy["<b>Caddy</b><br/>TLS (Origin CA), reverse proxy :443"]
            adminapi["<b>admin-api</b><br/>Spring Boot + Spring Security<br/>panel admina SSR (JTE, htmx) · ADR-0022<br/>consumer SQS · procedura wydania · ADR-0023"]
            pg[("<b>Postgres</b><br/>próbki, joby,<br/>rejestr modeli, logi")]
        end

        subgraph BATCH["AWS Batch · ADR-0003 / ADR-0010"]
            qspot[["kolejka <b>spot</b><br/><i>domyślna</i>"]]
            qod[["kolejka <b>ondemand</b><br/><i>tryb awaryjny</i>"]]
            workers["<b>Workery pipeline'u</b><br/>EC2 CPU · skalowanie do zera<br/>generacja LLM (llama.cpp / Ollama)<br/>trening XGBoost · ewaluacja"]
        end

        s3[("<b>S3</b><br/>modele, profile cech, datasety,<br/>próbki, backupy,<br/>lustro wag LLM · ADR-0014")]
        ecr[("<b>ECR</b><br/>obrazy: Lambda,<br/>workery, admin-api")]
        cw["<b>CloudWatch</b><br/>logi i metryki wszystkich usług,<br/>alarmy, Budgets"]
    end

    %% ===== Zewnętrzne =====
    hf["<b>Hugging Face</b><br/>źródło wag lokalnych LLM"]
    gh["<b>GitHub Actions</b><br/>CI/CD · OIDC<br/><i>admin-start.yml</i>"]

    %% ===== Przepływ: klient =====
    client -->|"HTTPS"| web
    web -->|"POST /evaluate<br/>X-Origin-Verify"| apigw
    apigw --> lambda
    lambda -.->|"wpis logu"| sqs

    %% ===== Przepływ: admin =====
    admin -->|"HTTPS"| proxy
    proxy --> caddy
    caddy --> adminapi
    adminapi --> pg
    sqs -.->|"odbiór paczkami"| adminapi

    %% ===== Retraining =====
    adminapi -->|"SubmitJob<br/>(wybór kolejki)"| qspot
    adminapi -->|"SubmitJob"| qod
    qspot --> workers
    qod --> workers
    workers <-->|"wagi LLM, próbki,<br/>modele, metryki"| s3
    BATCH -.->|"zmiana stanu joba"| eb
    eb -.-> sqsjobs
    workers -.->|"postęp"| sqsjobs
    sqsjobs -.->|"odbiór"| adminapi
    adminapi -->|"procedura wydania:<br/>wersja + alias champion"| lambda

    %% ===== Artefakty i infrastruktura =====
    lambda -.->|"model championa"| s3
    adminapi -.->|"pg_dump"| s3
    hf -.->|"jednorazowa kopia<br/>(przypięta wersja)"| s3
    gh -->|"push obrazów"| ecr
    gh -->|"wrangler deploy"| web
    gh -.->|"start instancji"| EC2
    eb -.->|"02:00 zatrzymanie<br/>(bezpiecznik kosztu)"| EC2

    %% ===== Style =====
    classDef actor fill:#E3FCEF,stroke:#36B37E,color:#172B4D
    classDef ext fill:#F4F5F7,stroke:#97A0AF,color:#172B4D
    classDef store fill:#FFFAE6,stroke:#FFC400,color:#172B4D
    classDef compute fill:#DEEBFF,stroke:#4C9AFF,color:#172B4D
    classDef queue fill:#EAE6FF,stroke:#6554C0,color:#172B4D
    class client,admin actor
    class hf,gh,proxy ext
    class web compute
    class s3,ecr,pg store
    class apigw,lambda,caddy,adminapi,workers,cw compute
    class sqs,sqsjobs,qspot,qod queue
    class eb compute
```

**Legenda:** linia ciągła — wywołanie synchroniczne; przerywana — asynchroniczne / dostęp do artefaktów.

### Kluczowe granice
- **Inference jest odcięte od ciężkiej pracy.** Lambda nie dotyka Postgresa ani Batcha — tylko zwraca wynik i wrzuca log do SQS.
- **Ścieżka klienta nie zależy od EC2.** Worker → API Gateway → Lambda działa przy zatrzymanej instancji panelu (ADR-0022, ADR-0024). Przeglądarka klienta nie łączy się z API Gateway.
- **Publiczne API nie tworzy instancji.** admin-api jedynie zleca joby do kolejek Batch; cyklem życia instancji zarządza Batch.
- **Granica języków.** Java (admin-api) i Python (Lambda, workery) nie wołają się bezpośrednio — tylko przez Batch, SQS, S3 i aliasy Lambdy (ADR-0011).
- **Jedno źródło cech.** Lambda i workery używają tego samego `packages/features/` (ADR-0002).

## Luki, które ujawnił diagram (wszystkie rozstrzygnięte)

1. ~~**Uwierzytelnianie i role klient/admin**~~ — rozstrzygnięte w ADR-0011: klient anonimowy, admin loguje się przez Spring Security w admin-api.
2. ~~**Jak Lambda dostaje model championa**~~ — rozstrzygnięte w ADR-0012: model i profil cech z S3 (wersja w `MODEL_URI` wersji Lambdy), promocja = nowa wersja + przełączenie aliasu.
3. ~~**Status jobów**~~ — rozstrzygnięte w ADR-0013: zdarzenia Batch → EventBridge → SQS `job-events` → admin-api; postęp od workerów do tej samej kolejki.
4. ~~**Skąd workery biorą wagi LLM**~~ — rozstrzygnięte w ADR-0014: lustro w S3 z przypiętymi wersjami i SHA-256; każdy job pobiera wagi z S3, bez połączeń z Hugging Face w trakcie pipeline'u.
