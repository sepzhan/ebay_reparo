package com.ebay.cloud.reparo.multisku;

public enum InterfaceTags {

    sp(0),eth0(1),eth1(2),eth2(3),eth3(4),eth4(5),eth5(6),eth6(7), eth7(8), eth8(9), eth9(10);
    private int idx;
    private InterfaceTags(int idx) {
        this.idx = idx;
    }
    public int getIdx() {
        return idx;
    }
}
