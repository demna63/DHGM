# Source code of DHGM (GPL)

DHGM is a derivative work of ATAK-CIV under the GPL-3.0. The complete source of every released APK is:

1. this repository at the tag of the release (`v*`), and
2. ATAK-CIV at the tag that `ATAK_REF` in `.github/workflows/build-dhgm.yml` names (now `4.6.0.5`).

`tools/apply-dhgm-overlay.sh` puts the first onto the second; the workflow builds the APKs on Linux.
Questions about the source: [Issues](https://github.com/demna63/DHGM/issues).

---

# წყაროს კოდის მიღება

DHGM არის **ATAK-CIV-ის წარმოებული ნაშრომი (derivative work)** GPL-3.0 ლიცენზიით.
ბინარის (APK) გავრცელებისას უნდა მიეწოდოს შესაბამისი წყაროს კოდი ან წერილობითი
შეთავაზება მის მიღებაზე.

## სრული წყარო (რეკომენდებული)

1. **DHGM ცვლილებები** — ეს repository:
   ```
   git clone https://github.com/demna63/DHGM.git
   ```

2. **ATAK-CIV ბაზა** — pinned tag (იხ. `ATAK_REF` workflow-ში):
   ```
   git clone --branch 4.6.0.5 --recurse-submodules \
     https://github.com/deptofdefense/AndroidTacticalAssaultKit-CIV.git atak
   cd DHGM && ./tools/apply-dhgm-overlay.sh
   ```

3. **APK აწყობა** — Linux-ზე (იხ. `docs/development.md`, `.github/workflows/build-dhgm.yml`).
   macOS-ზე native build არ მუშაობს; გამოიყენეთ GitHub Actions artifact.

## GitHub Releases

თაგებით (`v*`) გამოქვეყნებულ release-ებზე APK artifact ერთვება.
წყაროსთან შესაბამისი commit იგივე tag-ზეა მიბმული.

## კონტაქტი

წყაროს მიღების მოთხოვნისთვის: GitHub Issues — https://github.com/demna63/DHGM/issues
