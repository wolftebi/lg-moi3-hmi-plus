# HMI+ voor de CUPRA Ateca: eerste compatibiliteitsanalyse

**Status: alleen offline onderzoek. Geen bevestigde Ateca-versie en geen installatiepakket.**
Welke software voor de gebruikersinterface (HMI) staat er op de unit? Bouwjaar en softwareversienummer geven daarop geen sluitend antwoord.

Onderzocht: [broncode 256ae1b1](https://github.com/wolftebi/lg-moi3-hmi-plus/tree/256ae1b1c13ddefe3c61e41f770b86bbe19bc9bc) als basis van deze onderzoeksbranch. Het [oorspronkelijke project](https://github.com/jilleb/lg-moi3-hmi-plus) en de [licentie](../LICENSE.MD) blijven leidend. Dit is geen officiële uitgave.

## Referentie en aanwijzingen

| Bron | Software | HMI | Wat weten we? |
| --- | --- | --- | --- |
| [HMI+ README](../README.md#compatibility) en [FAQ](../FAQ.md) | 1988 / 1989 | `H42.325.153` | Bevestigd voor LG MOI3, platform `MQB37_SE_HIGH_EU`. |
| [CUPRA-updates](https://www.cupra.com/en/new-owners/ota-updates/updates-other-vehicles) | 0888 (OUN2) | Niet vermeld voor deze unit | Uitrol voor de CUPRA Ateca. Geen bewijs van de geïnstalleerde versie of HMI+ ondersteuning. |
| [SEAT Ateca 2021, melding #27](https://github.com/jilleb/lg-moi3-hmi-plus/issues/27) | 0870 | `H40.272.284` | De melder kreeg een klein prototype voor het instellingenmenu gecompileerd. Geen bevestigde werkende HMI+ installatie. |
| [SEAT Tarraco, reactie bij #3](https://github.com/jilleb/lg-moi3-hmi-plus/issues/3) | 0889 | `H40.272.324` | Voorbeeld van een andere auto met H40. Niet overnemen als Ateca-profiel. |
| Te onderzoeken CUPRA Ateca | Onbekend | Onbekend | Nog geen versiegegevens uit de auto en geen vergelijking met de originele softwarebestanden. |

**Beslissing:** behandel 0888 en 0889 voorlopig als niet ondersteund. Een andere HMI-versie vraagt om een eigen vergelijking; ze bewijst niet dat alle onderdelen onbruikbaar zijn. Gebruik geen pakket voor 1988/1989 als proef en verander de controles niet.

## Welke delen hangen van de uitvoering af?

| Onderdeel | Wat doet de broncode? | Hoe toetsen we dit offline? |
| --- | --- | --- |
| Softwareversie | [module_tools.py](../Tools/hmi-oncar/module_tools.py#L38-L57) vergelijkt het door de module opgegeven doel met de verwachte SHA-256 van het originele hoofd-JAR. [ModuleDiscovery.java](../Tools/hmi-oncar/src/moi3/oncar/ModuleDiscovery.java#L15-L28) controleert standaard ook de doelversie. [selftest_arm.py](../Tools/hmi-oncar/selftest_arm.py#L16-L24) noemt expliciet de H42-referentie. | Vergelijk, uitsluitend met rechtmatig beschikbare lokale referenties, het originele hoofd-JAR met het doel van de release. Een foto kan een afwijkende versie aantonen, geen bestandsidentiteit. |
| Tegels en weergave | De lijst in [module_tools.py](../Tools/hmi-oncar/module_tools.py#L8-L19) bevat acht fabrieksklassen die de tegelsoftware in de referentieversie vervangt. [HostedTileSkin.java](../Tools/hmi-local/overlay/performance/src/moi3/performance/HostedTileSkin.java#L33-L56) vereist een bruikbaar profiel voor de actieve vormgeving. [PerformanceExtension.java](../Tools/hmi-local/overlay/performance/src/moi3/performance/PerformanceExtension.java#L57-L68) gebruikt fabrieksdiensten om tegels te tonen. | Vergelijk klassen, methoden en schermprofielen afzonderlijk. Een overeenkomstige klassenaam is niet voldoende. |
| Toerenteller | [VehicleSources.java](../Tools/hmi-datamonitor/src/moi3/datamonitor/VehicleSources.java#L69-L83) leest het bestaande motortoerentalsignaal. [TileFeed.java](../Tools/hmi-datamonitor/src/moi3/datamonitor/TileFeed.java#L83-L108) geeft de status, meetwaarde en eenheid door. [VehicleReadings.java](../Tools/hmi-local/overlay/performance/src/moi3/performance/VehicleReadings.java#L38-L53) en de [RPM-weergave](../Tools/hmi-local/overlay/performance/src/moi3/performance/VehicleReadings.java#L241-L246) onderscheiden een geldig nulpunt van een ontbrekende meting. | Controleer de ontvangende interface en simuleer een geldig toerental, nul, een ontbrekende waarde, een verouderde waarde en een verkeerde eenheid. Geen conclusie over de werkelijke signalen zonder metingen. |
| Android Auto in de cockpit | Volgens de [bouwhandleiding](../BUILD.md#verify-and-package) bevat een volledig pakket ook platformspecifieke Android Auto-onderdelen buiten de Java-code. | Apart onderzoeken. Een werkende tegel zegt niets over kaartprojectie naar het instrumentenpaneel. |

## Offline test: controle van de doelversie

Drie synthetische gevallen getest met de ongewijzigde Python-functie `inspect`: overeenkomend doel **aanvaard**, afwijkend doel **afgewezen**, ontbrekend doel **afgewezen**. De test gebruikt verzonnen controlegegevens, geen bestanden uit een auto. De test leest alleen metadata en de kop van een fictief klassebestand. Hij start geen Java-code, ARM-runtime, simulator of voertuig.

<details>
<summary>Test herhalen met Python 3.11+ vanuit de hoofdmap van deze branch</summary>

```sh
PYTHONPATH="$PWD/Tools/hmi-oncar" python3 -B - <<'PY'
import hashlib
import tempfile
import zipfile
from pathlib import Path
import module_tools as m

def digest(label):
    return hashlib.sha256(label.encode("ascii")).hexdigest()

def check(directory, declared, expected):
    path = directory / "sample.jar"
    attrs = {
        "Manifest-Version": "1.0",
        "Moi3-Module-Id": "sample",
        "Moi3-Module-Api": "1",
        "Moi3-Module-Class": "sample.Entry",
    }
    if declared is not None:
        attrs["Moi3-Target-Main-SHA256"] = declared
    with zipfile.ZipFile(path, "w") as archive:
        archive.writestr("META-INF/MANIFEST.MF", m.manifest(attrs))
        # Alleen een Java 8-header. Geen uitvoerbare Java-code.
        archive.writestr("sample/Entry.class", bytes.fromhex("cafebabe00000034"))
    try:
        m.inspect(path, set(), digest("reference"))
    except ValueError as exc:
        if str(exc) != "Module targets another supplier build":
            raise
        actual = "afgewezen"
    else:
        actual = "aanvaard"
    if actual != expected:
        raise AssertionError((expected, actual))
    print(actual)


with tempfile.TemporaryDirectory() as tmp:
    check(Path(tmp), digest("reference"), "aanvaard")
    check(Path(tmp), digest("different"), "afgewezen")
    check(Path(tmp), None, "afgewezen")
PY
```

Verwacht, in volgorde: `aanvaard`, `afgewezen`, `afgewezen`. Een overeenkomst is geen bewijs dat een module kan starten of veilig is.

</details>

## Volgende stap

1. Noteer bij stilstand de softwareversie, de volledige HMI-versie inclusief achtervoegsel, het onderdeelnummer en de hardwareversie. Noteer platform en softwaretrein als ze zichtbaar zijn. Alleen de informatiepagina's bekijken. Geen serienummer, VIN, QR-code of persoonlijke gegevens delen. Plaats geen foto's of fabrieksbestanden in deze openbare fork.
2. Vergelijk met de referentie hierboven. Bij een afwijkend of onbekend profiel blijft installatie buiten beeld. Voor een echte technische vergelijking zijn de bijbehorende leveranciersbibliotheken en een passende testomgeving nodig; zie [BUILD.md](../BUILD.md) en [de uitbreidingsgids](EXTENDING.md).
3. De [offline klok- en toerentaltest](#offline-proef-klok-en-toerental) draait zonder auto. Een volledige test van de tegel op de juiste fabriekssoftware staat nog open.

Geen firmware, leveranciersbestanden, gewijzigde controles, USB-pakketten of wijzigingen aan voertuiginstellingen in deze analyse.

## Offline proef: klok en toerental

**De desktoptest slaagt. Dit is geen bevestiging van Ateca-compatibiliteit.** De test werkt alleen met tijdstippen en meetwaarden die we zelf invoeren. Er is geen verbinding met een auto en er ontstaat geen installatiepakket.

Start vanuit de hoofdmap van `ateca-dev` met Python 3.11+ en een JDK met compiler (getest met Java 21):

```sh
python3 tests/ateca/run.py
```

[Startscript](../tests/ateca/run.py) · [Testgevallen](../tests/ateca/AtecaBench.java)

| Proef | Uitkomst op de desktop |
| --- | --- |
| Klok kiezen | De tijdmodule kiest de pagina met de analoge klok. De test verbergt de pagina en selecteert haar opnieuw. |
| Volledige dag | Alle 86.400 hele seconden geven de verwachte uur-, minuut- en secondehoek. De referentie komt uit Java LocalTime. |
| Geen kloksignaal | 13 ontbrekende of ongeldige invoeren geven geen tijd. Bij verlies van de tijdbron tekent de klok nog de rand en 12 markeringen, maar geen wijzers. |
| Verversen | Bij 999 ms geen nieuwe meting, bij 1.000 ms wel. Ook getest: middernacht, gelijke tijd, uitval, een nieuwe tegel na terugkeer en verandering van accentkleur. |
| Tekenen | 243 combinaties van 3 zelfgekozen afmetingen, 9 posities en 9 invoeren. Getoetst: de eindpunten van de lijnen en de richting van de wijzers. Dit zijn geen metingen van een Ateca-scherm. |
| Toerental | 5 getallen, waaronder geldige nul en een waarde boven de schaal, plus 12 onbruikbare signalen. Een ontbrekende meting resulteert in `--` in plaats van 0 rpm. |

### Wat is echt en wat is nagebootst?

De proef compileert onder andere de originele klokweergave, wijzerberekening, indeling en uitlezing van toerental. Uit de grotere klassen haalt het startscript uitsluitend de ongewijzigde methoden voor het opvragen en verversen van de klok. De test vervangt de tijdservice, de grafische bibliotheek, het opstarten van de tegel, het thema en de aanroepmomenten van het scherm. De test registreert lijncoördinaten, geen pixels van een echte head-unit. Bij terugkeer maakt de test zelf een nieuw tegelobject; de navigatie en het bewaren van voorkeuren door de auto zijn dus niet getest. De toerentalproef controleert de verwerking van aangeboden signalen, niet de beschikbaarheid van een signaal of een echte toerenteller in de auto.

**Controle op testgevoeligheid:** in drie afzonderlijke tijdelijke kopieën is telkens één fout geïntroduceerd: een verkeerde hoek van de secondewijzer, een te late controle op 1.000 ms en een ontbrekende meting die als 0 rpm wordt weergegeven. De test wees elk van deze kopieën af. De fouten zijn niet opgenomen in de branch.

### Eerstvolgende vergelijking met de Ateca

Controleer bij de juiste HMI-versie of de tijdservice bestaat, of de tijdvelden dezelfde volgorde hebben en of het fabriekssysteem de tegel kan openen, verbergen en herstellen. De klok heeft geen motorgegevens nodig, maar is wel afhankelijk van deze tijdservice. De test gebruikt geen H40- of H42-fabrieksbibliotheken. Ook grafische versnelling, opstarten, USB en herstel zijn niet getest.
