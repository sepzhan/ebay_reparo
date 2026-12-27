package com.ebay.cloud.reparo.circuitbreaker.factor;

public class FactorParams {
    public FactorParams(Integer weight, Double score) {
        super();
        this.weight = weight;
        this.score = score;
    }

    private Integer weight;
    private Double score;

    public Integer getWeight() {
        return weight;
    }

    public void setWeight(Integer weight) {
        this.weight = weight;
    }

    public Double getScore() {
        return score;
    }

    public void setScore(Double score) {
        this.score = score;
    }
}
