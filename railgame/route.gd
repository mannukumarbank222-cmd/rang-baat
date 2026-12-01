extends RefCounted
class_name Route
## Patna Jn -> New Delhi (02251 Vande Bharat Spl timetable) -> SMVD Katra (22439 Vande Bharat).
## Times are minutes from midnight of day 1; km from Patna. Platform numbers from ixigo.

const TRAIN1 := "02251"
const TRAIN2 := "22439"

# code, hindi, english, punjabi/urdu extra, km, arr(min), dep(min), pf, state, big
const S := [
	["PNBE", "पटना जंक्शन", "PATNA JN", "پٹنہ جنکشن", 0.0, -1, 600, 5, "BR", true],
	["ARA", "आरा जंक्शन", "ARA JN", "آرہ جنکشن", 50.0, 638, 640, 2, "BR", true],
	["BXR", "बक्सर", "BUXAR", "بکسر", 118.0, 685, 687, 2, "BR", false],
	["DDU", "पं. दीन दयाल उपाध्याय जंक्शन", "PT. DEEN DAYAL UPADHYAYA JN", "پنڈت دین دیال اپادھیائے جنکشن", 212.0, 790, 800, 3, "UP", true],
	["PRYJ", "प्रयागराज जंक्शन", "PRAYAGRAJ JN", "پریاگ راج جنکشن", 365.0, 935, 940, 3, "UP", true],
	["CNB", "कानपुर सेंट्रल", "KANPUR CENTRAL", "کانپور سینٹرل", 560.0, 1070, 1075, 2, "UP", true],
	["ALJN", "अलीगढ़ जंक्शन", "ALIGARH JN", "علی گڑھ جنکشن", 869.0, 1253, 1255, 4, "UP", true],
	["NDLS", "नई दिल्ली", "NEW DELHI", "نئی دہلی", 1000.0, 1410, 1800, 9, "DL", true],
	["UMB", "अंबाला छावनी जंक्शन", "AMBALA CANT JN", "ਅੰਬਾਲਾ ਛਾਉਣੀ ਜੰਕਸ਼ਨ", 1199.0, 1930, 1932, 7, "HR", true],
	["LDH", "लुधियाना जंक्शन", "LUDHIANA JN", "ਲੁਧਿਆਣਾ ਜੰਕਸ਼ਨ", 1312.0, 1999, 2001, 2, "PB", true],
	["JRC", "जालंधर छावनी", "JALANDHAR CANTT", "ਜਲੰਧਰ ਛਾਉਣੀ", 1365.0, 2040, 2042, 1, "PB", true],
	["PTKC", "पठानकोट छावनी", "PATHANKOT CANTT", "ਪਠਾਨਕੋਟ ਛਾਉਣੀ", 1478.0, 2115, 2117, 2, "PB", true],
	["JAT", "जम्मू तवी", "JAMMU TAWI", "جموں توی", 1577.0, 2203, 2205, 1, "JK", true],
	["SVDK", "श्री माता वैष्णो देवी कटरा", "SHRI MATA VAISHNO DEVI KATRA", "شری ماتا ویشنو دیوی کٹرا", 1655.0, 2300, -1, 2, "JK", true],
]

# bridges (approximate positions): from_km, to_km, hindi name
const BRIDGES := [
	[33.4, 34.9, "कोईलवर पुल, सोन नदी"],
	[361.0, 362.0, "नैनी पुल, यमुना नदी"],
	[994.5, 995.3, "यमुना पुल, दिल्ली"],
	[1325.0, 1326.1, "सतलुज पुल, फिल्लौर"],
	[1430.0, 1431.4, "ब्यास नदी पुल"],
	[1494.0, 1495.2, "रावी नदी पुल"],
	[1574.0, 1574.6, "तवी नदी पुल"],
	[1605.0, 1605.8, "पहाड़ी नाला पुल"],
	[1628.0, 1628.9, "पहाड़ी नाला पुल"],
]
# tunnels on the Jammu - Katra hill section (approximate)
const TUNNELS := [[1598.0, 1599.2], [1612.0, 1614.1], [1620.5, 1621.3], [1637.0, 1638.6], [1646.0, 1646.9]]

const COACHES := ["C18", "C17", "C16", "C15", "C14", "C13", "C12", "E2", "E1", "C11", "C10", "C9", "C8", "C7", "C6", "C5", "C4", "C3", "C2", "C1"]

static func count() -> int:
	return S.size()

static func code(i: int) -> String: return S[i][0]
static func hi(i: int) -> String: return S[i][1]
static func en(i: int) -> String: return S[i][2]
static func extra(i: int) -> String: return S[i][3]
static func km(i: int) -> float: return S[i][4]
static func arr(i: int) -> int: return S[i][5]
static func dep(i: int) -> int: return S[i][6]
static func pf(i: int) -> int: return S[i][7]
static func state(i: int) -> String: return S[i][8]
static func big(i: int) -> bool: return S[i][9]
static func punjab(i: int) -> bool: return S[i][8] == "PB" or S[i][8] == "HR"

static func train_no(i: int) -> String:
	# leg 1 up to New Delhi, leg 2 after it
	return TRAIN1 if i < 7 or (i == 7) else TRAIN2

static func train_no_for_leg(after_station: int) -> String:
	return TRAIN1 if after_station < 7 else TRAIN2

static func dest_hi(leg_station: int) -> String:
	return "नई दिल्ली" if leg_station < 7 else "श्री माता वैष्णो देवी कटरा"

static func dest_en(leg_station: int) -> String:
	return "New Delhi" if leg_station < 7 else "Shri Mata Vaishno Devi Katra"

static func from_hi(leg_station: int) -> String:
	return "पटना जंक्शन" if leg_station < 7 else "नई दिल्ली"

static func from_en(leg_station: int) -> String:
	return "Patna Junction" if leg_station < 7 else "New Delhi"

static func digits_hi(n: String) -> String:
	var w := ["शून्य", "एक", "दो", "तीन", "चार", "पाँच", "छह", "सात", "आठ", "नौ"]
	var out := []
	for c in n:
		out.append(w[int(c)])
	return " ".join(out)

static func digits_en(n: String) -> String:
	var w := ["zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine"]
	var out := []
	for c in n:
		out.append(w[int(c)])
	return " ".join(out)

static func hhmm(m: float) -> String:
	var t := int(floor(m)) % 1440
	if t < 0: t += 1440
	return "%02d:%02d" % [t / 60, t % 60]

static func hilly(km_: float) -> bool:
	return km_ > 1580.0

static func in_tunnel(km_: float) -> bool:
	for t in TUNNELS:
		if km_ >= t[0] and km_ <= t[1]:
			return true
	return false
