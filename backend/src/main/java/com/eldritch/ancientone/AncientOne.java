package com.eldritch.ancientone;

import com.eldritch.game.Monster;

public class AncientOne {
    private String id;
    private String image;
    private String imageback;
    private String description;
    private int doom;
    private final String reckoning;
    private Monster.DerivedProfile cultistsProfile;
    private Monster.DerivedProfile awakenedCultistsProfile;
    private String cultistsSpecial;
    private String awakenedCultistsSpecial;
    private int[] mythosStage1 = {1, 2, 1};
    private int[] mythosStage2 = {2, 3, 1};
    private int[] mythosStage3 = {2, 4, 0};
    private String awakeningRule;
    private String finalMysteryTitleRu;

    public AncientOne() {
        this.reckoning = null;
    }

    public AncientOne(String id, String image, String imageback, String description, int doom) {
        this(id, image, imageback, description, doom, null, null);
    }

    public AncientOne(String id, String image, String imageback, String description, int doom, String reckoning) {
        this(id, image, imageback, description, doom, reckoning, null);
    }

    public AncientOne(String id, String image, String imageback, String description, int doom, String reckoning,
                      Monster.DerivedProfile cultistsProfile) {
        this.id = id;
        this.image = image;
        this.imageback = imageback;
        this.description = description;
        this.doom = doom;
        this.reckoning = reckoning;
        this.cultistsProfile = cultistsProfile;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getImage() {
        return image;
    }

    public void setImage(String image) {
        this.image = image;
    }

    public String getImageback() {
        return imageback;
    }

    public void setImageback(String imageback) {
        this.imageback = imageback;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public int getDoom() {
        return doom;
    }

    public void setDoom(int doom) {
        this.doom = doom;
    }

    public String getReckoning() {
        return reckoning;
    }

    public Monster.DerivedProfile getCultistsProfile() {
        return cultistsProfile;
    }

    public void setCultistsProfile(Monster.DerivedProfile cultistsProfile) {
        this.cultistsProfile = cultistsProfile;
    }

    public Monster.DerivedProfile getAwakenedCultistsProfile() {
        return awakenedCultistsProfile != null ? awakenedCultistsProfile : cultistsProfile;
    }

    public void setAwakenedCultistsProfile(Monster.DerivedProfile awakenedCultistsProfile) {
        this.awakenedCultistsProfile = awakenedCultistsProfile;
    }

    public String getCultistsSpecial() {
        return cultistsSpecial;
    }

    public void setCultistsSpecial(String cultistsSpecial) {
        this.cultistsSpecial = cultistsSpecial;
    }

    public String getAwakenedCultistsSpecial() {
        return awakenedCultistsSpecial != null ? awakenedCultistsSpecial : cultistsSpecial;
    }

    public void setAwakenedCultistsSpecial(String awakenedCultistsSpecial) {
        this.awakenedCultistsSpecial = awakenedCultistsSpecial;
    }

    public int[] getMythosStage1() {
        return mythosStage1;
    }

    public void setMythosStage1(int[] mythosStage1) {
        if (mythosStage1 != null && mythosStage1.length == 3) {
            this.mythosStage1 = mythosStage1;
        }
    }

    public int[] getMythosStage2() {
        return mythosStage2;
    }

    public void setMythosStage2(int[] mythosStage2) {
        if (mythosStage2 != null && mythosStage2.length == 3) {
            this.mythosStage2 = mythosStage2;
        }
    }

    public int[] getMythosStage3() {
        return mythosStage3;
    }

    public void setMythosStage3(int[] mythosStage3) {
        if (mythosStage3 != null && mythosStage3.length == 3) {
            this.mythosStage3 = mythosStage3;
        }
    }

    public String getAwakeningRule() {
        return awakeningRule;
    }

    public void setAwakeningRule(String awakeningRule) {
        this.awakeningRule = awakeningRule;
    }

    public String getFinalMysteryTitleRu() {
        return finalMysteryTitleRu;
    }

    public void setFinalMysteryTitleRu(String finalMysteryTitleRu) {
        this.finalMysteryTitleRu = finalMysteryTitleRu;
    }
}
