package com.mclauncher.core.model;

import java.util.LinkedHashMap;
import java.util.Map;

/** assets/indexes/&lt;id&gt;.json */
public class AssetIndex {
    public Map<String, Obj> objects = new LinkedHashMap<>();
    public boolean map_to_resources;
    public boolean virtual;

    public static class Obj {
        public String hash;
        public long size;
    }
}
