// Sample texts for "Wstaw przykład" (WF-C-15, S14). Synthetic, written for this page; no
// personal data. The labels name the style only: the model may rate either text either way.
// Both have at least 300 tokens, the minimum the evaluation service accepts.

const CASUAL = `W zeszłym tygodniu postanowiłem wreszcie ogarnąć balkon. Stały tam trzy puste skrzynki, zepsuty rower i worek ziemi, który kupiłem chyba dwa lata temu. Plan był prosty: godzina roboty, potem kawa. Skończyło się na całej sobocie, dwóch wyprawach do sklepu i bólu pleców.

Najpierw rower. Myślałem, że wystarczy napompować koła, ale łańcuch zardzewiał tak, że nie chciał się nawet ruszyć. Sąsiad z dołu zobaczył, jak się z nim męczę, i przyniósł jakiś spray. Nie wiem, co to było, śmierdziało okropnie, ale pomogło! Pogadaliśmy przy okazji o jego pomidorach. Podobno w tym roku ma ich tyle, że rozdaje po klatce.

No i te pomidory mnie zainspirowały. Kupiłem sześć sadzonek, bazylię i coś, co pani w sklepie nazwała szałwią, chociaż mam wątpliwości, bo pachnie zupełnie inaczej. Ziemia z worka okazała się twarda jak beton, więc rozbijałem ją łopatką, a potem po prostu młotkiem. Pies patrzył na mnie z progu z miną, jakby chciał powiedzieć, że trzeba było zostać na kanapie.

Pod wieczór wszystko stało w miarę równo. Podlałem, usiadłem na odwróconym wiadrze, bo krzesła jeszcze nie mam, i wypiłem tę kawę, zimną już zresztą. Fajnie było. Naprawdę. Z góry widać kawałek parku i tramwaj, który skręca przy szkole, a o tej porze robi się cicho.

Teraz codziennie rano sprawdzam, czy coś urosło. Na razie urosła głównie trawa, nie mam pojęcia skąd. Jedna sadzonka trochę zwiędła, więc przestawiłem ją do cienia i trzymam kciuki. Jeśli do sierpnia zjem chociaż jednego własnego pomidora, uznam to za sukces. A jak nie, to zawsze zostaje sąsiad.

Rower dalej stoi. Obiecałem sobie, że zajmę się nim w przyszłą sobotę, ale znam siebie i wiem, jak to się skończy: znowu znajdę coś pilniejszego, a potem przyjdzie jesień.`;

const FORMAL = `Miejska zieleń pełni w miastach funkcje, które wykraczają poza walory estetyczne. Drzewa i krzewy obniżają temperaturę powietrza w okresach upałów, zatrzymują część wód opadowych oraz ograniczają stężenie pyłów w pobliżu ruchliwych ulic. Z tego powodu planowanie terenów zielonych stało się istotnym elementem polityki przestrzennej wielu samorządów.

Pierwszym zagadnieniem, które należy uwzględnić, jest dostępność. Tereny zielone powinny znajdować się w odległości umożliwiającej dojście pieszo, w szczególności dla osób starszych oraz rodzin z małymi dziećmi. Rozmieszczenie parków wyłącznie na obrzeżach miasta nie spełnia tego warunku, nawet jeżeli ich łączna powierzchnia jest znaczna. Wskazane jest zatem tworzenie mniejszych skwerów pomiędzy istniejącą zabudową.

Drugim zagadnieniem jest gospodarowanie wodą. Intensywne opady powodują przeciążenie kanalizacji, natomiast okresy suszy zwiększają koszty utrzymania roślin. Ogrody deszczowe, niecki chłonne oraz nawierzchnie przepuszczalne pozwalają zatrzymać wodę w miejscu opadu i wykorzystać ją w późniejszym czasie. Rozwiązania te wymagają jednak regularnej konserwacji, której koszt należy uwzględnić już na etapie projektu.

Trzecim zagadnieniem jest dobór gatunków. Rośliny powinny być odporne na zasolenie gleby, ograniczoną przestrzeń dla korzeni oraz wysoką temperaturę. Stosowanie wielu gatunków zmniejsza ryzyko, że pojedyncza choroba lub szkodnik doprowadzi do utraty znacznej części drzewostanu.

Realizacja powyższych założeń wymaga współpracy jednostek odpowiedzialnych za drogi, sieci podziemne i ochronę środowiska. Równie ważny jest udział mieszkańców, którzy najlepiej znają sposób użytkowania poszczególnych miejsc. Konsultacje prowadzone przed rozpoczęciem prac pozwalają uniknąć kosztownych zmian oraz zwiększają akceptację dla inwestycji. Odrębną kwestią pozostaje monitorowanie efektów. Pomiary temperatury, wilgotności gleby oraz stanu zdrowotnego drzew umożliwiają ocenę, czy przyjęte rozwiązania przynoszą oczekiwane rezultaty. Zgromadzone dane powinny być publikowane w przystępnej formie, ponieważ przejrzystość sprzyja zaufaniu i ułatwia planowanie kolejnych działań.

Podsumowując, skuteczne kształtowanie zieleni miejskiej zależy od połączenia wiedzy przyrodniczej, stabilnego finansowania i stałego dialogu z mieszkańcami.`;

/** Keys are the values of the `przyklad` query parameter: a number, never text. */
export const EXAMPLES = {
  "1": { style: "casual", text: CASUAL },
  "2": { style: "formal", text: FORMAL },
} as const;

export type ExampleId = keyof typeof EXAMPLES;

/** Text of the requested example, or an empty form for a missing or unknown number. */
export function exampleText(id: string | undefined): string {
  return id === "1" || id === "2" ? EXAMPLES[id].text : "";
}
