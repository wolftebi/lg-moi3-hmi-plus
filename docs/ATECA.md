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
3. **Eerste voorgestelde proef in een simulator:** de [kloktegel](../Tools/hmi-oncar/features/src/moi3/features/TimeModule.java) tonen, van pagina wisselen en opnieuw openen. Zo testen we de schermindeling zonder live motorgegevens nodig te hebben. Pas daarna de [toerenteller](../Tools/hmi-oncar/features/src/moi3/features/SportDialsModule.java) met testwaarden. Een geslaagde simulatorproef is geen toestemming om te installeren.

Geen firmware, leveranciersbestanden, gewijzigde controles, USB-pakketten of wijzigingen aan voertuiginstellingen in deze analyse.
