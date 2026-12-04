extends RefCounted
class_name Route
## 15909 Avadh Assam Express, Barauni Jn -> Bathinda Jn (real halts and timetable).
## Times are minutes from midnight of day 1; km from Barauni. Platform numbers approximate.

const TRAIN1 := "15909"
const TRAIN2 := "15909"
const NAME_HI := "अवध असम एक्सप्रेस"
const NAME_EN := "Avadh Assam Express"
const NIGHT := -1

# code, hindi, english, punjabi/urdu extra, km, arr(min), dep(min), pf, state, big
const S := [
	["BJU", "बरौनी जंक्शन", "BARAUNI JN", "", 0.0, -1, 860, 4, "BR", true],
	["DSS", "दलसिंहसराय", "DALSINGH SARAI", "", 27.0, 888, 890, 2, "BR", false],
	["SPJ", "समस्तीपुर जंक्शन", "SAMASTIPUR JN", "", 51.0, 925, 935, 3, "BR", true],
	["DOL", "ढोली", "DHOLI", "", 78.0, 963, 965, 1, "BR", false],
	["MFP", "मुजफ्फरपुर जंक्शन", "MUZAFFARPUR JN", "", 103.0, 1000, 1005, 2, "BR", true],
	["HJP", "हाजीपुर जंक्शन", "HAJIPUR JN", "", 156.0, 1053, 1058, 3, "BR", true],
	["SEE", "सोनपुर जंक्शन", "SONPUR JN", "", 162.0, 1068, 1073, 1, "BR", false],
	["CPR", "छपरा जंक्शन", "CHHAPRA JN", "", 216.0, 1170, 1180, 3, "BR", true],
	["EKMA", "एकमा", "EKMA", "", 243.0, 1210, 1212, 1, "BR", false],
	["SV", "सिवान जंक्शन", "SIWAN JN", "", 276.0, 1245, 1250, 2, "BR", true],
	["MW", "मैरवा", "MAIRWA", "", 298.0, 1268, 1270, 1, "BR", false],
	["BHTR", "भाटपार रानी", "BHATPAR RANI", "", 312.0, 1278, 1280, 1, "UP", false],
	["BTT", "भटनी जंक्शन", "BHATNI JN", "", 325.0, 1295, 1297, 2, "UP", true],
	["DEOS", "देवरिया सदर", "DEORIA SADAR", "", 346.0, 1320, 1325, 1, "UP", false],
	["GKP", "गोरखपुर जंक्शन", "GORAKHPUR JN", "", 395.0, 1410, 1425, 2, "UP", true],
	["KLD", "खलीलाबाद", "KHALILABAD", "", 430.0, 1462, 1464, 1, "UP", false],
	["BST", "बस्ती", "BASTI", "", 460.0, 1487, 1490, 1, "UP", false],
	["MUR", "मनकापुर जंक्शन", "MANKAPUR JN", "", 521.0, 1535, 1537, 2, "UP", false],
	["GD", "गोंडा जंक्शन", "GONDA JN", "", 549.0, 1565, 1570, 3, "UP", true],
	["BBK", "बाराबंकी जंक्शन", "BARABANKI JN", "", 638.0, 1673, 1675, 1, "UP", false],
	["LKO", "लखनऊ", "LUCKNOW", "", 666.0, 1750, 1760, 4, "UP", true],
	["BLM", "बालामऊ जंक्शन", "BALAMAU JN", "", 735.0, 1848, 1850, 1, "UP", false],
	["HRI", "हरदोई", "HARDOI", "", 768.0, 1882, 1884, 2, "UP", false],
	["SPN", "शाहजहाँपुर", "SHAHJAHANPUR", "", 830.0, 1976, 1978, 2, "UP", false],
	["BE", "बरेली", "BAREILLY", "", 901.0, 2060, 2065, 3, "UP", true],
	["RMU", "रामपुर", "RAMPUR", "", 964.0, 2123, 2125, 1, "UP", false],
	["MB", "मुरादाबाद", "MORADABAD", "", 992.0, 2175, 2190, 4, "UP", true],
	["AMRO", "अमरोहा", "AMROHA", "", 1022.0, 2226, 2228, 1, "UP", false],
	["HPU", "हापुड़", "HAPUR", "", 1096.0, 2280, 2282, 2, "UP", false],
	["PKW", "पिलखुआ", "PILKHUA", "", 1107.0, 2294, 2296, 1, "UP", false],
	["GZB", "गाज़ियाबाद", "GHAZIABAD", "", 1133.0, 2346, 2348, 3, "UP", true],
	["DLI", "पुरानी दिल्ली", "OLD DELHI", "", 1152.0, 2395, 2410, 9, "DL", true],
	["DKZ", "दिल्ली किशनगंज", "DELHI KISHANGANJ", "", 1155.0, 2422, 2424, 1, "DL", false],
	["SSB", "शकूरबस्ती", "SHAKURBASTI", "", 1163.0, 2436, 2438, 2, "DL", false],
	["NNO", "नांगलोई", "NANGLOI", "", 1170.0, 2446, 2448, 1, "DL", false],
	["BGZ", "बहादुरगढ़", "BAHADURGARH", "", 1182.0, 2459, 2461, 1, "HR", false],
	["ROK", "रोहतक जंक्शन", "ROHTAK JN", "", 1222.0, 2495, 2497, 3, "HR", true],
	["JIND", "जींद जंक्शन", "JIND JN", "", 1280.0, 2535, 2537, 2, "HR", true],
	["NRW", "नरवाना जंक्शन", "NARWANA JN", "", 1313.0, 2562, 2564, 1, "HR", false],
	["TUN", "टोहाना", "TOHANA", "", 1339.0, 2584, 2586, 1, "HR", false],
	["JHL", "जाखल जंक्शन", "JAKHAL JN", "", 1351.0, 2602, 2604, 2, "HR", false],
	["BRZ", "बरेटा", "BARETA", "ਬਰੇਟਾ", 1365.0, 2616, 2618, 1, "PB", false],
	["BLZ", "बुढलाडा", "BUDHLADA", "ਬੁਢਲਾਡਾ", 1381.0, 2631, 2633, 1, "PB", false],
	["MSZ", "मानसा", "MANSA", "ਮਾਨਸਾ", 1397.0, 2646, 2648, 1, "PB", false],
	["MAUR", "मौड़", "MAUR", "ਮੌੜ", 1416.0, 2662, 2664, 1, "PB", false],
	["BTI", "बठिंडा जंक्शन", "BATHINDA JN", "ਬਠਿੰਡਾ ਜੰਕਸ਼ਨ", 1449.0, 2735, -1, 4, "PB", true],
]

# bridges (approximate positions): from_km, to_km, hindi name
const BRIDGES := [
	[17.0, 17.4, "बलान नदी पुल"],
	[48.5, 49.0, "बूढ़ी गंडक पुल, समस्तीपुर"],
	[100.5, 101.0, "बूढ़ी गंडक पुल, मुजफ्फरपुर"],
	[158.6, 159.8, "गंडक पुल, हाजीपुर-सोनपुर"],
	[388.0, 388.6, "राप्ती नदी पुल, गोरखपुर"],
	[590.0, 591.6, "घाघरा पुल (एल्गिन ब्रिज)"],
	[663.0, 663.5, "गोमती नदी पुल, लखनऊ"],
	[989.0, 989.8, "रामगंगा पुल, मुरादाबाद"],
	[1060.0, 1061.2, "गंगा पुल, गढ़मुक्तेश्वर"],
	[1149.0, 1150.2, "यमुना पुल (लोहे का पुल), दिल्ली"],
]
const TUNNELS := []

# loco + 23 LHB coaches (15909 as per indiarailinfo, Nov 2026) (front to rear)
const COACHES := ["WAP-7", "HCP", "EOG", "GN", "B1", "B2", "B3", "B4", "B5", "B6", "A1", "A2", "HA1", "PC", "S1", "S2", "S3", "S4", "S5", "S6", "GN", "GN", "GN", "EOG"]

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
static func punjab(i: int) -> bool: return S[i][8] == "PB"

static func train_no(_i: int) -> String:
	return TRAIN1

static func train_no_for_leg(_after_station: int) -> String:
	return TRAIN1

static func dest_hi(_leg_station: int) -> String:
	return "बठिंडा जंक्शन"

static func dest_en(_leg_station: int) -> String:
	return "Bathinda Junction"

static func from_hi(_leg_station: int) -> String:
	return "बरौनी जंक्शन"

static func from_en(_leg_station: int) -> String:
	return "Barauni Junction"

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
	return false

static func in_tunnel(km_: float) -> bool:
	for t in TUNNELS:
		if km_ >= t[0] and km_ <= t[1]:
			return true
	return false
