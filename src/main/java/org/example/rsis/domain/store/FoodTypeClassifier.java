package org.example.rsis.domain.store;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 공공데이터 출처는 업종을 주지 않으므로 상호·대표 메뉴의 단어로 업종을 추정한다.
 * 상호에 나온 단어는 2점, 대표 메뉴는 1점으로 세어 가장 높은 업종을 고르고, 동점이면 enum 순서가 앞선 업종을 고른다.
 * 하나도 맞지 않으면 {@link FoodType#ETC}. 관리자가 바로잡을 수 있게 되면 그 값을 우선한다.
 */
public final class FoodTypeClassifier {

    private static final Map<FoodType, List<String>> KEYWORDS = new EnumMap<>(FoodType.class);

    static {
        KEYWORDS.put(FoodType.KOREAN, List.of(
                "국밥", "돼지국밥", "밀면", "냉면", "칼국수", "국수", "한정식", "백반", "비빔밥", "곤드레", "돌솥",
                "갈비", "불고기", "삼겹", "고기", "구이", "곱창", "막창", "족발", "보쌈", "수육", "순대",
                "찌개", "전골", "곰탕", "설렁탕", "삼계탕", "해장국", "복국", "대구탕", "아구", "아귀",
                "횟집", "회센터", "물회", "장어", "꼼장어", "해물", "조개", "대게", "전복", "생선", "갈치", "샤브",
                "한식", "식당", "밥상", "정식",
                "재첩", "추어탕", "빈대떡", "파전", "백숙", "한우", "특수부위", "갈빗살", "등심", "안심", "채끝", "항정",
                "흑돼지", "돼지", "대창", "특양", "낙지", "쭈꾸미", "주꾸미", "꼬막", "육회", "육전", "붕어", "고등어",
                "모듬회", "활어", "약선", "코리안"));
        KEYWORDS.put(FoodType.CHINESE, List.of(
                "중식", "중화", "반점", "짜장", "짬뽕", "탕수육", "마라", "딤섬", "교자", "완탕", "마파두부", "만두", "양꼬치",
                "탄탄면", "우육", "베이징덕", "오향장육", "깐소새우", "광동"));
        KEYWORDS.put(FoodType.JAPANESE, List.of(
                "일식", "초밥", "스시", "사시미", "오마카세", "라멘", "우동", "소바", "돈까스", "돈카츠", "카츠",
                "텐동", "규동", "덮밥", "이자카야", "야키토리", "후토마끼",
                "가스", "가츠", "히츠마부시", "아나고", "가이세키", "회석", "세세리", "츠쿠네", "시메사바", "네기도로", "후구"));
        KEYWORDS.put(FoodType.WESTERN, List.of(
                "양식", "파스타", "피자", "스테이크", "리조또", "리조토", "브런치", "비스트로", "오스테리아",
                "트라토리아", "레스토랑", "카르보나라", "스페인", "타파스", "멕시칸", "타코",
                "프렌치", "이탤리언", "이탈리안", "유러피언", "뇨끼", "샤퀴테리", "타야린", "카펠리니", "포터하우스",
                "Steak", "Pasta", "스파게티"));
        KEYWORDS.put(FoodType.FASTFOOD, List.of(
                "버거", "햄버거", "치킨", "통닭", "후라이드", "핫도그", "샌드위치", "토스트"));
        KEYWORDS.put(FoodType.SNACK, List.of(
                "분식", "떡볶이", "김밥", "어묵", "오뎅", "호떡", "튀김", "씨앗호떡", "비빔당면", "유부주머니"));
        KEYWORDS.put(FoodType.DESSERT, List.of(
                "디저트", "베이커리", "빵", "제과", "케이크", "빙수", "젤라또", "아이스크림", "마카롱", "도넛",
                "와플", "타르트", "쿠키", "팥",
                "크로아상", "크루아상", "바게트", "마들렌", "피낭시에", "팽오쇼콜라", "과자점", "크럼블", "마스카포네"));
        KEYWORDS.put(FoodType.DRINK, List.of(
                "카페", "커피", "로스터", "라떼", "에이드", "주스", "찻집", "전통차", "맥주", "브루어리", "와인", "포차", "아메리카노", "우유", "블렌드"));
    }

    private FoodTypeClassifier() {
    }

    public static FoodType classify(String name, String representativeMenu) {
        String title = name == null ? "" : name;
        String menu = representativeMenu == null ? "" : representativeMenu;
        FoodType best = FoodType.ETC;
        int bestScore = 0;
        for (var entry : KEYWORDS.entrySet()) {
            int score = 0;
            for (String keyword : entry.getValue()) {
                if (title.contains(keyword)) {
                    score += 2;
                }
                if (menu.contains(keyword)) {
                    score += 1;
                }
            }
            if (score > bestScore) {
                best = entry.getKey();
                bestScore = score;
            }
        }
        return best;
    }
}
