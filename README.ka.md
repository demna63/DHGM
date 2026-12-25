<p align="center"><img src="docs/images/social-preview.png" alt="ილუსტრაცია: ორი დრონი და მათი კვალი DHGM-ის რუკაზე" width="860"></p>

<p align="center"><a href="README.md">English</a> · <b>ქართული</b></p>

# DHGM: DroneHub Georgia Map

რუკის აპი Android ტელეფონისა და ტაბლეტისთვის, რომელიც დრონებს ცოცხლად აჩვენებს ერთ ქსელში მყოფ გუნდს. აგებულია
[ATAK-CIV](https://github.com/deptofdefense/AndroidTacticalAssaultKit-CIV) 4.6-ზე, მუშაობს ქართულად და ინგლისურად. დრონებს
[DroneHub GCS](https://github.com/demna63/DroneHub-GCS) აწვდის, ჩვენი მართვის სადგური PX4-ისა და ArduPilot-ისთვის.

**[ჩამოტვირთვა](https://github.com/demna63/DHGM/releases/latest)** · [საიტი](https://demna63.github.io/DHGM/) · [შეგვატყობინე ხარვეზი](https://github.com/demna63/DHGM/issues)

## რას აკეთებს

- **დრონები რუკაზე:** პოზიცია, კურსი, სიმაღლე და სიჩქარე ყველა აპარატისთვის, რომელსაც სადგური ხედავს.
- **პანელი თითო დრონისთვის:** ბატარეა, რეჟიმი, GPS, რადიოკავშირი, მანძილი და მიმართულება შენგან.
- **მიყოლა და კვალი:** ერთი შეხება დრონს ცენტრში სვამს, მეორე მიჰყვება. განვლილი გზა რუკაზე რჩება.
- **გაფრთხილება:** დაბალი ბატარეა, სუსტი კავშირი, დაბრუნება ან failsafe, ხმითა და ვიბრაციით.
- **კავშირის დაკარგვა:** ბოლო პოზიცია, სიმაღლე და დრო რჩება, რომ აპარატი მოძებნო.
- **ATAK-იდან:** ოფლაინ რუკები, ნიშნულები, მარშრუტები, გაზომვა და ჩატი ერთ ქსელში მყოფ მოწყობილობებს შორის.

DHGM დრონებს მხოლოდ აჩვენებს. მართვა არ შეუძლია.

## დაყენება

1. [ბოლო ვერსიიდან](https://github.com/demna63/DHGM/releases/latest) დააყენე `DHGM-…-app.apk`, მერე `DHGM-Drones-…apk`.
   Play Protect გაგაფრთხილებს, რადგან ფაილები Play Store-დან არ არის: **More details → Install anyway**.
   [როგორ შეამოწმო, რომ ჩვენია](docs/distribution.md#play-protect).
2. DHGM-ში გახსენი Plugin Management და ჩართე „დრონები“.
3. DroneHub GCS-ში: **აპის პარამეტრები → ტელემეტრია → DHGM → DHGM-ზე გადაცემა**.
4. დრონი რუკაზე გამოჩნდება. პანელისთვის ხელსაწყოების ზოლში დააჭირე დრონის ხატულას, მერე **„ავტო“**, ან ჩაწერე
   კომპიუტერის მისამართი, მაგალითად `192.168.1.20:8790`.

კომპიუტერი და Android მოწყობილობა ერთ Wi-Fi ქსელში უნდა იყოს, როუტერში client isolation გამორთული. სრული ინსტრუქცია:
[docs/usage.md](docs/usage.md).

> **DHGM Drones 0.5.0 და უფრო ძველი** თვითონ 14550 პორტს ირჩევს. DroneHub GCS 1.4.1-თან ან უფრო ახალთან მისამართი `:8790`-ით ჩაწერე.

### დრონის გარეშე

```bash
git clone https://github.com/demna63/DHGM.git && cd DHGM
pip install -r bridge/requirements.txt
python3 bridge/dhgm_bridge.py --sim --sim-drones 3 --plugin-tcp 0.0.0.0:8790
```

## დეველოპერებისთვის

[აგებულება](docs/development.md) · [პლაგინის პროტოკოლი](docs/phase2-drone-panel.md) · [ATAK-ის განახლება](docs/atak-upgrade.md) ·
[გამოქვეყნება და ხელმოწერა](docs/distribution.md) · [შემოწმების სია](docs/smoke-test.md)

## ლიცენზია

[GPLv3](LICENSE), როგორც ATAK-CIV. იხ. [NOTICE](NOTICE) და [წყაროს კოდი](SOURCE_CODE.md). ეს დამოუკიდებელი პროექტია და არ არის
დაკავშირებული TAK Product Center-თან ან აშშ-ის მთავრობასთან. ATAK და TAK მათი სავაჭრო ნიშნებია.
