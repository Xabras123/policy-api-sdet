"""Resume los XML de Surefire/Failsafe en una tabla Markdown para el job summary de GitHub Actions."""
import glob
import sys
import xml.etree.ElementTree as ET

SUITES = {
    "Unitarias": "app/target/surefire-reports/TEST-*.xml",
    "Integración (DynamoDB)": "app/target/failsafe-reports/TEST-*.xml",
    "API (LocalStack)": "api-tests/target/surefire-reports/TEST-*.xml",
}

rows, failed_any = [], False
for name, pattern in SUITES.items():
    total = failures = errors = skipped = 0
    time = 0.0
    for path in glob.glob(pattern):
        suite = ET.parse(path).getroot()
        total += int(suite.get("tests", 0))
        failures += int(suite.get("failures", 0))
        errors += int(suite.get("errors", 0))
        skipped += int(suite.get("skipped", 0))
        time += float(suite.get("time", 0) or 0)
    broken = failures + errors
    failed_any |= broken > 0
    icon = "❌" if broken else ("⚪" if total == 0 else "✅")
    rows.append(f"| {icon} {name} | {total} | {total - broken - skipped} | {broken} | {skipped} | {time:.1f}s |")

print("## Resultados de pruebas\n")
print("| Suite | Total | OK | Fallidas | Omitidas | Tiempo |")
print("|---|---:|---:|---:|---:|---:|")
print("\n".join(rows))
print("\nEl reporte Allure completo está en el artifact **allure-report** (abrir `index.html`).")
sys.exit(0)
