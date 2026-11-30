package com.playrang.railpilot;

/** 15909 Avadh Assam Express, Barauni Jn to Bathinda Jn (real halts and timetable). */
final class Route {
  static final String TRAIN_NO = "15909";
  static final String TRAIN_HI = "अवध असम एक्सप्रेस";
  static final String TRAIN_EN = "Avadh Assam Express";

  static final class St {
    final String code, hi, en, state;
    final double km;      // from Barauni
    int arr, dep;         // minutes from day-1 00:00
    final int pf;
    St(String code, String hi, String en, String state, double km, String arr, String dep, int pf) {
      this.code = code; this.hi = hi; this.en = en; this.state = state; this.km = km; this.pf = pf;
      this.arr = parse(arr); this.dep = parse(dep);
    }
    int haltMin() { return Math.max(0, dep - arr); }
    boolean junctionSlow() { return haltMin() >= 5; }
    boolean punjab() { return "PB".equals(state); }
  }

  static int parse(String t) {
    if (t == null) return -1;
    String[] p = t.split(":");
    return Integer.parseInt(p[0]) * 60 + Integer.parseInt(p[1]);
  }

  static final St[] S = {
    new St("BJU", "बरौनी जंक्शन", "Barauni Junction", "BR", 0, "14:10", "14:20", 4),
    new St("DSS", "दलसिंहसराय", "Dalsingh Sarai", "BR", 27, "14:48", "14:50", 2),
    new St("SPJ", "समस्तीपुर जंक्शन", "Samastipur Junction", "BR", 51, "15:25", "15:35", 3),
    new St("DOL", "ढोली", "Dholi", "BR", 78, "16:03", "16:05", 1),
    new St("MFP", "मुजफ्फरपुर जंक्शन", "Muzaffarpur Junction", "BR", 103, "16:40", "16:45", 2),
    new St("HJP", "हाजीपुर जंक्शन", "Hajipur Junction", "BR", 156, "17:33", "17:38", 3),
    new St("SEE", "सोनपुर जंक्शन", "Sonpur Junction", "BR", 162, "17:48", "17:53", 1),
    new St("CPR", "छपरा जंक्शन", "Chhapra Junction", "BR", 216, "19:30", "19:40", 3),
    new St("EKMA", "एकमा", "Ekma", "BR", 243, "20:10", "20:12", 1),
    new St("SV", "सिवान जंक्शन", "Siwan Junction", "BR", 276, "20:45", "20:50", 2),
    new St("MW", "मैरवा", "Mairwa", "BR", 298, "21:08", "21:10", 1),
    new St("BHTR", "भाटपार रानी", "Bhatpar Rani", "UP", 312, "21:18", "21:20", 1),
    new St("BTT", "भटनी जंक्शन", "Bhatni Junction", "UP", 325, "21:35", "21:37", 2),
    new St("DEOS", "देवरिया सदर", "Deoria Sadar", "UP", 346, "22:00", "22:05", 1),
    new St("GKP", "गोरखपुर जंक्शन", "Gorakhpur Junction", "UP", 395, "23:30", "23:45", 2),
    new St("KLD", "खलीलाबाद", "Khalilabad", "UP", 430, "00:22", "00:24", 1),
    new St("BST", "बस्ती", "Basti", "UP", 460, "00:47", "00:50", 1),
    new St("MUR", "मनकापुर जंक्शन", "Mankapur Junction", "UP", 521, "01:35", "01:37", 2),
    new St("GD", "गोंडा जंक्शन", "Gonda Junction", "UP", 549, "02:05", "02:10", 3),
    new St("BBK", "बाराबंकी जंक्शन", "Barabanki Junction", "UP", 638, "03:53", "03:55", 1),
    new St("LKO", "लखनऊ", "Lucknow", "UP", 666, "05:10", "05:20", 4),
    new St("BLM", "बालामऊ जंक्शन", "Balamau Junction", "UP", 735, "06:48", "06:50", 1),
    new St("HRI", "हरदोई", "Hardoi", "UP", 768, "07:22", "07:24", 2),
    new St("SPN", "शाहजहाँपुर", "Shahjahanpur", "UP", 830, "08:56", "08:58", 2),
    new St("BE", "बरेली", "Bareilly", "UP", 901, "10:20", "10:25", 3),
    new St("RMU", "रामपुर", "Rampur", "UP", 964, "11:23", "11:25", 1),
    new St("MB", "मुरादाबाद", "Moradabad", "UP", 992, "12:15", "12:30", 4),
    new St("AMRO", "अमरोहा", "Amroha", "UP", 1022, "13:06", "13:08", 1),
    new St("HPU", "हापुड़", "Hapur", "UP", 1096, "14:00", "14:02", 2),
    new St("PKW", "पिलखुआ", "Pilkhua", "UP", 1107, "14:14", "14:16", 1),
    new St("GZB", "गाज़ियाबाद", "Ghaziabad", "UP", 1133, "15:06", "15:08", 3),
    new St("DLI", "पुरानी दिल्ली", "Old Delhi", "DL", 1152, "15:55", "16:10", 9),
    new St("DKZ", "दिल्ली किशनगंज", "Delhi Kishanganj", "DL", 1155, "16:22", "16:24", 1),
    new St("SSB", "शकूरबस्ती", "Shakurbasti", "DL", 1163, "16:36", "16:38", 2),
    new St("NNO", "नांगलोई", "Nangloi", "DL", 1170, "16:46", "16:48", 1),
    new St("BGZ", "बहादुरगढ़", "Bahadurgarh", "HR", 1182, "16:59", "17:01", 1),
    new St("ROK", "रोहतक जंक्शन", "Rohtak Junction", "HR", 1222, "17:35", "17:37", 3),
    new St("JIND", "जींद जंक्शन", "Jind Junction", "HR", 1280, "18:15", "18:17", 2),
    new St("NRW", "नरवाना जंक्शन", "Narwana Junction", "HR", 1313, "18:42", "18:44", 1),
    new St("TUN", "टोहाना", "Tohana", "HR", 1339, "19:04", "19:06", 1),
    new St("JHL", "जाखल जंक्शन", "Jakhal Junction", "HR", 1351, "19:22", "19:24", 2),
    new St("BRZ", "बरेटा", "Bareta", "PB", 1365, "19:36", "19:38", 1),
    new St("BLZ", "बुढलाडा", "Budhlada", "PB", 1381, "19:51", "19:53", 1),
    new St("MSZ", "मानसा", "Mansa", "PB", 1397, "20:06", "20:08", 1),
    new St("MAUR", "मौड़", "Maur", "PB", 1416, "20:22", "20:24", 1),
    new St("BTI", "बठिंडा जंक्शन", "Bathinda Junction", "PB", 1449, "21:35", "22:00", 4),
  };

  static final String[] PA = {
    "ਬਰੇਟਾ", "ਬੁਢਲਾਡਾ", "ਮਾਨਸਾ", "ਮੌੜ", "ਬਠਿੰਡਾ ਜੰਕਸ਼ਨ"
  };

  static String punjabiName(St s) {
    switch (s.code) {
      case "BRZ": return PA[0];
      case "BLZ": return PA[1];
      case "MSZ": return PA[2];
      case "MAUR": return PA[3];
      case "BTI": return PA[4];
      default: return s.hi;
    }
  }

  /** Rivers on the way (approximate positions). */
  static final class Bridge {
    final String hi; final double fromKm, toKm; final int limit;
    Bridge(String hi, double a, double b, int limit) { this.hi = hi; fromKm = a; toKm = b; this.limit = limit; }
  }

  static final Bridge[] BRIDGES = {
    new Bridge("बूढ़ी गंडक नदी", 98.6, 98.9, 75),
    new Bridge("गंडक नदी", 158.6, 159.4, 50),
    new Bridge("घाघरा नदी", 596.0, 597.1, 60),
    new Bridge("रामगंगा नदी", 986.5, 987.0, 75),
    new Bridge("गंगा नदी (गढ़मुक्तेश्वर)", 1061.0, 1061.9, 60),
    new Bridge("यमुना नदी (लोहे का पुल)", 1148.6, 1149.4, 30),
  };

  static {
    // make times strictly increasing across midnight
    int add = 0, last = -1;
    for (St s : S) {
      int a = s.arr + add;
      if (last >= 0 && a < last - 120) { add += 1440; a += 1440; }
      s.arr = a;
      int d = s.dep + add;
      if (d < a) { add += 1440; d += 1440; }
      s.dep = d;
      last = d;
    }
  }

  static String hhmm(double minutes) {
    int m = (int) Math.floor(minutes);
    m = ((m % 1440) + 1440) % 1440;
    return String.format(java.util.Locale.US, "%02d:%02d", m / 60, m % 60);
  }

  static String digitsHi(String n) {
    String[] w = {"शून्य", "एक", "दो", "तीन", "चार", "पाँच", "छह", "सात", "आठ", "नौ"};
    StringBuilder b = new StringBuilder();
    for (char c : n.toCharArray()) { if (b.length() > 0) b.append(' '); b.append(w[c - '0']); }
    return b.toString();
  }

  static String digitsEn(String n) {
    String[] w = {"zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine"};
    StringBuilder b = new StringBuilder();
    for (char c : n.toCharArray()) { if (b.length() > 0) b.append(' '); b.append(w[c - '0']); }
    return b.toString();
  }

  private Route() {}
}
