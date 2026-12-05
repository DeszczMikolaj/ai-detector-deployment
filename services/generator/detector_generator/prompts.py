"""Teksty wejściowe pomiaru (PO-05): początki akapitów napisane na potrzeby projektu (bez danych z korpusu).
Szablon jak w fiksturze job-params.v1 („kontynuacja-akapitu”)."""

TEMPLATE = "Kontynuuj poniższy tekst w tym samym stylu i rejestrze:\n\n{tekst_poczatku}"

PARAGRAPHS = [
    "W małych miastach jesień zaczyna się zwykle od rynku. Najpierw znikają stoliki przed kawiarniami, potem "
    "kwiaciarki przenoszą wiadra z astrami pod zadaszenie, a na końcu nawet gołębie wydają się mniej zajęte.",
    "Rada gminy przyjęła wczoraj uchwałę w sprawie modernizacji oświetlenia ulicznego. Według wstępnych "
    "szacunków wymiana lamp na energooszczędne pozwoli obniżyć rachunki o blisko jedną trzecią.",
    "Kiedy po raz pierwszy wszedłem do pracowni dziadka, uderzył mnie zapach żywicy i oleju lnianego. Na półkach "
    "stały słoiki z gwoździami posortowanymi według długości, a każdy miał ręcznie napisaną etykietę.",
    "Badania prowadzone w ostatnich latach pokazują, że regularny ruch wpływa nie tylko na kondycję fizyczną, "
    "lecz także na zdolność koncentracji. Szczególnie wyraźny efekt obserwuje się u osób pracujących przy biurku.",
    "Przepis na pierogi z kapustą i grzybami przekazywano w naszej rodzinie z pokolenia na pokolenie. Babcia "
    "zawsze powtarzała, że najważniejsze jest ciasto, które nie może być ani za twarde, ani za klejące.",
    "Nowa linia kolejowa ma połączyć dwa największe miasta regionu w niecałą godzinę. Inwestycja budzi jednak "
    "kontrowersje wśród mieszkańców wsi, przez które przebiegać będzie trasa.",
    "Szanowni Państwo, uprzejmie informujemy, że w związku z pracami konserwacyjnymi w przyszły wtorek budynek "
    "biblioteki będzie nieczynny. Książki wypożyczone do tego dnia można zwracać w czwartek bez opłat.",
    "Wspinaczka zimowa wymaga zupełnie innego przygotowania niż letnia. Krótki dzień, niska temperatura i "
    "zmienne warunki śniegowe sprawiają, że nawet znana trasa potrafi zaskoczyć doświadczonego turystę.",
    "Sztuczna inteligencja coraz częściej pomaga lekarzom w analizie zdjęć rentgenowskich. Algorytmy potrafią "
    "wskazać zmiany, które łatwo przeoczyć, ale ostateczna decyzja wciąż należy do człowieka.",
    "Na jeziorze o świcie panowała zupełna cisza. Mgła unosiła się nisko nad wodą, a jedynym dźwiękiem było "
    "skrzypienie dulek, kiedy wiosłowaliśmy powoli w stronę wyspy.",
]


def prompts(n: int) -> list[str]:
    return [TEMPLATE.format(tekst_poczatku=PARAGRAPHS[i % len(PARAGRAPHS)]) for i in range(n)]
