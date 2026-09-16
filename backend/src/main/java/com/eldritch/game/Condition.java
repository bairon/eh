package com.eldritch.game;

public class Condition {
    private String id;
    private String name;
    private String action;
    private String basetest;
    private String basesuccess;
    private String basefailure;
    private String reckoningtest;
    private String reckoningsuccess;
    private String reckoningfailure;
    private String reckoningfinal;
    private String debuff;
    private String buff;
    private String contact;
    private String reckoningchoice;
    /** Card class: {@code madness}, {@code injury}, {@code boon}, … — see {@code conditions.properties}. */
    private String classification;
    private String description;

    public Condition(String id, String name, String action, String basetest,
                     String basesuccess, String basefailure, String reckoningtest,
                     String reckoningsuccess, String reckoningfailure, String reckoningfinal,
                     String debuff, String buff, String contact, String reckoningchoice,
                     String classification, String description) {
        this.id = id;
        this.name = name;
        this.action = action;
        this.basetest = basetest;
        this.basesuccess = basesuccess;
        this.basefailure = basefailure;
        this.reckoningtest = reckoningtest;
        this.reckoningsuccess = reckoningsuccess;
        this.reckoningfailure = reckoningfailure;
        this.reckoningfinal = reckoningfinal;
        this.debuff = debuff;
        this.buff = buff;
        this.contact = contact;
        this.reckoningchoice = reckoningchoice;
        this.classification = classification;
        this.description = description;
    }

    // Getters and Setters for all fields
    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }

    public String getBasetest() { return basetest; }
    public void setBasetest(String basetest) { this.basetest = basetest; }

    public String getBasesuccess() { return basesuccess; }
    public void setBasesuccess(String basesuccess) { this.basesuccess = basesuccess; }

    public String getBasefailure() { return basefailure; }
    public void setBasefailure(String basefailure) { this.basefailure = basefailure; }

    public String getReckoningtest() { return reckoningtest; }
    public void setReckoningtest(String reckoningtest) { this.reckoningtest = reckoningtest; }

    public String getReckoningsuccess() { return reckoningsuccess; }
    public void setReckoningsuccess(String reckoningsuccess) { this.reckoningsuccess = reckoningsuccess; }

    public String getReckoningfailure() { return reckoningfailure; }
    public void setReckoningfailure(String reckoningfailure) { this.reckoningfailure = reckoningfailure; }

    public String getReckoningfinal() { return reckoningfinal; }
    public void setReckoningfinal(String reckoningfinal) { this.reckoningfinal = reckoningfinal; }

    public String getDebuff() { return debuff; }
    public void setDebuff(String debuff) { this.debuff = debuff; }

    public String getBuff() { return buff; }
    public void setBuff(String buff) { this.buff = buff; }

    public String getContact() { return contact; }
    public void setContact(String contact) { this.contact = contact; }

    public String getReckoningchoice() { return reckoningchoice; }
    public void setReckoningchoice(String reckoningchoice) { this.reckoningchoice = reckoningchoice; }

    public String getClassification() { return classification; }
    public void setClassification(String classification) { this.classification = classification; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    @Override
    public String toString() {
        return "Condition{" +
                "id='" + id + '\'' +
                ", name='" + name + '\'' +
                ", action='" + action + '\'' +
                ", basetest='" + basetest + '\'' +
                ", basesuccess='" + basesuccess + '\'' +
                ", basefailure='" + basefailure + '\'' +
                ", reckoningtest='" + reckoningtest + '\'' +
                ", reckoningsuccess='" + reckoningsuccess + '\'' +
                ", reckoningfailure='" + reckoningfailure + '\'' +
                ", reckoningfinal='" + reckoningfinal + '\'' +
                '}';
    }
}