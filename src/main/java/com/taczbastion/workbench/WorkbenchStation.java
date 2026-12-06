package com.taczbastion.workbench;

import java.util.List;
import java.util.Locale;

/**
 * 专属战术制造台类型枚举：
 * - ARMOR：2×1 双格战术护具装配台（头盔/外挂/防弹衣/护肩护裆/弹挂/插板/魔术贴/人偶）
 * - ORDNANCE：1×1 单格军械爆破工作台（投掷物/阵地爆破/起爆排爆工兵工具/防爆补给箱）
 */
public enum WorkbenchStation {
    ARMOR("armor", "container.tacz_bnb.armor_workbench", List.of(
            "helmets", "helmet_modules", "vests", "chest_rigs", "plates", "misc"
    )),
    ORDNANCE("ordnance", "container.tacz_bnb.ordnance_workbench", List.of(
            "frag_blast", "flash", "smoke", "fire_chem", "demolition", "tools_crates"
    ));

    private final String id;
    private final String titleKey;
    private final List<String> categories;

    WorkbenchStation(String id, String titleKey, List<String> categories) {
        this.id = id;
        this.titleKey = titleKey;
        this.categories = categories;
    }

    public String id() {
        return id;
    }

    public String titleKey() {
        return titleKey;
    }

    public List<String> categories() {
        return categories;
    }

    public static WorkbenchStation byId(String raw) {
        if (raw != null) {
            String low = raw.toLowerCase(Locale.ROOT);
            for (WorkbenchStation station : values()) {
                if (station.id.equals(low)) {
                    return station;
                }
            }
        }
        return ARMOR;
    }
}
