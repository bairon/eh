package com.eldritch.game;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MythosServiceTest {

    @Test
    void greenMyth01LoadsIntroNameAndEffect() {
        Mythos myth01 = new MythosService().getGreenMythos().stream()
                .filter(m -> "green_myth_01".equals(m.getId()))
                .findFirst()
                .orElseThrow();
        assertEquals("Предложение", myth01.getName());
        assertEquals(MythosTextSubtype.EVENT, myth01.getTextSubtype());
        assertEquals(3, myth01.getSteps().size());
        assertTrue(myth01.getIntro().contains("рукопись невозможно расшифровать"));
        assertTrue(myth01.getEffect().contains("Тёмная сделка"));
        assertEquals("lead_investigator:optional(gain_dark_pact&discard_rumor:1)", myth01.getText());
    }

    @Test
    void greenMyth02LoadsIntroNameAndEffect() {
        Mythos myth02 = new MythosService().getGreenMythos().stream()
                .filter(m -> "green_myth_02".equals(m.getId()))
                .findFirst()
                .orElseThrow();
        assertEquals("Разорванный на куски", myth02.getName());
        assertEquals(List.of(MythosStep.Kind.OMEN, MythosStep.Kind.SURGE, MythosStep.Kind.CLUES),
                myth02.getSteps().stream().map(MythosStep::kind).toList());
        assertTrue(myth02.getIntro().contains("Незримые силы"));
        assertTrue(myth02.getEffect().contains("открытые врата"));
        assertEquals(
                "all_investigators_lose_health_for_every_gate_omen:1&if_no_gate_omen_advance_omen",
                myth02.getText());
    }

    @Test
    void greenMyth03ProcessWithReckoningDiscard() {
        Mythos myth03 = new MythosService().getGreenMythos().stream()
                .filter(m -> "green_myth_03".equals(m.getId()))
                .findFirst()
                .orElseThrow();
        assertEquals("Под наблюдением", myth03.getName());
        assertEquals(MythosTextSubtype.PROCESS, myth03.getTextSubtype());
        assertEquals("rest_forbidden", myth03.getText());
        assertEquals("discard", myth03.getProcessReckoning());
        assertTrue(myth03.getEffect().contains("не могут отдыхать"));
    }

    @Test
    void greenMyth04LoadsRisingTerror() {
        Mythos myth04 = new MythosService().getGreenMythos().stream()
                .filter(m -> "green_myth_04".equals(m.getId()))
                .findFirst()
                .orElseThrow();
        assertEquals("Нарастающий ужас", myth04.getName());
        assertEquals(MythosTextSubtype.EVENT, myth04.getTextSubtype());
        assertTrue(myth04.getIntro().contains("Полная луна"));
        assertTrue(myth04.getEffect().contains("эффект расплаты"));
        assertEquals(
                "play_reckoning_twice_for_monsters&if_no_reckoning_monsters_increase_doom:1",
                myth04.getText());
    }

    @Test
    void greenMyth05LoadsFromBeyond() {
        Mythos myth05 = new MythosService().getGreenMythos().stream()
                .filter(m -> "green_myth_05".equals(m.getId()))
                .findFirst()
                .orElseThrow();
        assertEquals("Извне", myth05.getName());
        assertTrue(myth05.getIntro().contains("Труп хозяина магазина"));
        assertTrue(myth05.getEffect().contains("карты Мифа"));
        assertEquals(
                "select(group_spend_half_IC_clues|play_reckoning_twice_for_mythos)&if_no_reckoning_mythos_increase_doom:1",
                myth05.getText());
    }

    @Test
    void greenMyth06LoadsBoundByDarkWill() {
        Mythos myth06 = new MythosService().getGreenMythos().stream()
                .filter(m -> "green_myth_06".equals(m.getId()))
                .findFirst()
                .orElseThrow();
        assertEquals("Связанный тёмной волей", myth06.getName());
        assertTrue(myth06.getIntro().contains("Бегите не останавливаясь"));
        assertTrue(myth06.getEffect().contains("состояния"));
        assertEquals("all_dice_is_1&play_reckoning_for_all_conditions", myth06.getText());
    }

    @Test
    void greenMyth07LoadsCallOfTheElders() {
        Mythos myth07 = new MythosService().getGreenMythos().stream()
                .filter(m -> "green_myth_07".equals(m.getId()))
                .findFirst()
                .orElseThrow();
        assertEquals("Призыв Старцев", myth07.getName());
        assertTrue(myth07.getIntro().contains("склад проникло"));
        assertTrue(myth07.getEffect().contains("культист"));
        assertEquals("spawn_one_monster_in_each_location_with:cultist", myth07.getText());
    }

    @Test
    void greenMyth08LoadsBankingServices() {
        Mythos myth08 = new MythosService().getGreenMythos().stream()
                .filter(m -> "green_myth_08".equals(m.getId()))
                .findFirst()
                .orElseThrow();
        assertEquals("Банковские услуги", myth08.getName());
        assertTrue(myth08.getIntro().contains("контракт"));
        assertTrue(myth08.getEffect().contains("Долг"));
        assertEquals(
                "lead_investigator:if(has_debt)(all_dice_is_1&play_reckoning:debt)else(gain_debt)",
                myth08.getText());
    }

    @Test
    void greenMyth09ProcessImpoverishment() {
        Mythos myth09 = new MythosService().getGreenMythos().stream()
                .filter(m -> "green_myth_09".equals(m.getId()))
                .findFirst()
                .orElseThrow();
        assertEquals("Обнищание", myth09.getName());
        assertEquals(MythosTextSubtype.PROCESS, myth09.getTextSubtype());
        assertTrue(myth09.getIntro().contains("запертыми дверями"));
        assertTrue(myth09.getEffect().contains("резерва"));
        assertEquals("on_enter:discard_all_reserve&reserve_forbidden", myth09.getText());
        assertEquals("discard&fill_reserve:4_top_assets", myth09.getProcessReckoning());
    }

    @Test
    void greenMyth10LoadsUnexpectedBetrayal() {
        Mythos myth10 = new MythosService().getGreenMythos().stream()
                .filter(m -> "green_myth_10".equals(m.getId()))
                .findFirst()
                .orElseThrow();
        assertEquals("Неожиданное предательство", myth10.getName());
        assertTrue(myth10.getIntro().contains("предательству соратника"));
        assertTrue(myth10.getEffect().contains("актив-союзник"));
        assertEquals("each_investigator:if(has_ally_asset)(lose_health:3&discard_ally:1)", myth10.getText());
    }

    @Test
    void greenMyth11LoadsRiversOfBlood() {
        Mythos myth11 = new MythosService().getGreenMythos().stream()
                .filter(m -> "green_myth_11".equals(m.getId()))
                .findFirst()
                .orElseThrow();
        assertEquals("Реки крови", myth11.getName());
        assertTrue(myth11.getIntro().contains("Могучий талисман"));
        assertTrue(myth11.getEffect().contains("стойкость"));
        assertEquals(
                "lead_investigator:(select_discard_monster:1&lose_health:discarded_monster_toughness)",
                myth11.getText());
    }

    @Test
    void greenMyth12LoadsThatWhichGnaws() {
        Mythos myth12 = new MythosService().getGreenMythos().stream()
                .filter(m -> "green_myth_12".equals(m.getId()))
                .findFirst()
                .orElseThrow();
        assertEquals("То, что гложет", myth12.getName());
        assertTrue(myth12.getIntro().contains("подпольная организация"));
        assertTrue(myth12.getEffect().contains("1 врата"));
        assertEquals(
                "group_select_discard_gate:1&if_discarded_gate_omen_not_current:increase_doom:1",
                myth12.getText());
    }

    @Test
    void greenMyth13ProcessBorderControl() {
        Mythos myth13 = new MythosService().getGreenMythos().stream()
                .filter(m -> "green_myth_13".equals(m.getId()))
                .findFirst()
                .orElseThrow();
        assertEquals("Охрана границ", myth13.getName());
        assertEquals(MythosTextSubtype.PROCESS, myth13.getTextSubtype());
        assertTrue(myth13.getIntro().contains("досмотр"));
        assertTrue(myth13.getEffect().contains("задержан"));
        assertEquals("on_enter:lead_investigator_select_one:delayed", myth13.getText());
        assertEquals(
                "each_investigator_in_city:test:observation:onfailure:(delayed&gain_detained)&discard",
                myth13.getProcessReckoning());
    }

    @Test
    void greenMyth14LoadsSpatialInstability() {
        Mythos myth14 = new MythosService().getGreenMythos().stream()
                .filter(m -> "green_myth_14".equals(m.getId()))
                .findFirst()
                .orElseThrow();
        assertEquals("Пространственная нестабильность", myth14.getName());
        assertTrue(myth14.getIntro().contains("адвокатом"));
        assertTrue(myth14.getEffect().contains("текущее знамение"));
        assertEquals(
                "discard_all_gates_matching_current_omen&increase_doom:discarded_gates_count",
                myth14.getText());
    }

    @Test
    void greenMyth15LoadsNoRestForTheFallen() {
        Mythos myth15 = new MythosService().getGreenMythos().stream()
                .filter(m -> "green_myth_15".equals(m.getId()))
                .findFirst()
                .orElseThrow();
        assertEquals("Нет покоя павшим", myth15.getName());
        assertTrue(myth15.getIntro().contains("гниёт и разлагается"));
        assertTrue(myth15.getEffect().contains("Проклятие"));
        assertEquals(
                "discard_defeated_investigators_possessions&remove_defeated_investigators_from_play&lead_investigator:gain_cursed",
                myth15.getText());
    }

    @Test
    void greenMyth16LoadsNestOfVice() {
        Mythos myth16 = new MythosService().getGreenMythos().stream()
                .filter(m -> "green_myth_16".equals(m.getId()))
                .findFirst()
                .orElseThrow();
        assertEquals("Гнездо порока", myth16.getName());
        assertTrue(myth16.getIntro().contains("журнальную иллюстрацию"));
        assertTrue(myth16.getEffect().contains("артефакт"));
        assertEquals(
                "lead_investigator:(gain_artifact&test_die:if_1_2:(lose_health:2&lose_sanity:2))",
                myth16.getText());
    }

    @Test
    void greenMyth17LoadsBuyingInformation() {
        Mythos myth17 = new MythosService().getGreenMythos().stream()
                .filter(m -> "green_myth_17".equals(m.getId()))
                .findFirst()
                .orElseThrow();
        assertEquals("Покупка информации", myth17.getName());
        assertTrue(myth17.getIntro().contains("телефонной будки"));
        assertTrue(myth17.getEffect().contains("influence"));
        assertEquals("lead_investigator:test:influence:gain_clues:successes", myth17.getText());
    }

    @Test
    void yellowMyth01LoadsAncientGuardians() {
        Mythos myth01 = new MythosService().getYellowMythos().stream()
                .filter(m -> "yellow_myth_01".equals(m.getId()))
                .findFirst()
                .orElseThrow();
        assertEquals("Древние стражи", myth01.getName());
        assertEquals(List.of(MythosStep.Kind.OMEN, MythosStep.Kind.RECKONING, MythosStep.Kind.GATES),
                myth01.getSteps().stream().map(MythosStep::kind).toList());
        assertEquals("spawn_monsters_2:exp_location", myth01.getText());
    }

    @Test
    void greenMyth18LoadsChurchSupport() {
        Mythos myth18 = new MythosService().getGreenMythos().stream()
                .filter(m -> "green_myth_18".equals(m.getId()))
                .findFirst()
                .orElseThrow();
        assertEquals("Поддержка церкви", myth18.getName());
        assertTrue(myth18.getIntro().contains("священника"));
        assertTrue(myth18.getEffect().contains("Благословение"));
        assertEquals("lead_investigator:gain_bless", myth18.getText());
    }
}
