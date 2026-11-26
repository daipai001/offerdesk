#!/usr/bin/env python3
"""从公开的行政区划数据集生成 resources/data/cities.json。

数据源：Administrative-divisions-of-China（基于国家统计局区划代码）
        通过 jsDelivr 拉取，避免直连 GitHub。

用法：
    python docs/tools/gen-cities.py
    python docs/tools/gen-cities.py --out backend/src/main/resources/data/cities.json

分级约定（用于匹配时的优先级）：
    municipalities  直辖市，4 个
    prefectures     地级市 / 自治州 / 地区 / 盟 / 省直辖县级单位
    countyCities    县级市，用来命中"义乌""昆山"这类写法

所有以"市"结尾的名称在输出时会去掉"市"，与业务侧 `line.contains(city)` 的匹配方式对齐。
"""

import argparse
import json
import sys
import urllib.request
from datetime import date
from pathlib import Path

SOURCE_URL = ("https://cdn.jsdelivr.net/gh/modood/"
              "Administrative-divisions-of-China@master/dist/pca-code.json")
SOURCE_NOTE = "Administrative-divisions-of-China（基于国家统计局区划代码）"
DEFAULT_OUT = "backend/src/main/resources/data/cities.json"

# 省直辖县级单位，在二级节点里以这个名字出现
DIRECT_ADMIN = "省直辖县级行政区划"


def strip_city(name: str) -> str:
    """去掉结尾的"市"，保留其他后缀（自治州/地区/盟/林区）。"""
    return name[:-1] if name.endswith("市") and len(name) > 2 else name


def download(url: str) -> list:
    with urllib.request.urlopen(url, timeout=60) as resp:
        return json.loads(resp.read().decode("utf-8"))


def build(provinces: list) -> dict:
    municipalities, prefectures, county_cities = [], [], []
    seen = {}

    def add(bucket: list, name: str, level: int) -> None:
        if not name:
            return
        # 同名取最高优先级（数字小的层级胜出）
        if name in seen and seen[name] <= level:
            return
        seen[name] = level
        bucket.append(name)

    for province in provinces:
        pname = province.get("name", "")
        children = province.get("children") or []
        if pname.endswith("市"):
            add(municipalities, strip_city(pname), 1)
            continue  # 直辖市的二级节点是市辖区，不是城市
        for city in children:
            cname = city.get("name", "")
            grandchildren = city.get("children") or []
            if "直辖县级行政区划" in cname:
                # "省直辖县级行政区划" / "自治区直辖县级行政区划" 只是容器，不是城市
                for unit in grandchildren:
                    if unit.get("name", "").endswith("市"):
                        add(prefectures, strip_city(unit["name"]), 2)
                continue
            if cname.endswith("市"):
                add(prefectures, strip_city(cname), 2)
            else:
                add(prefectures, cname, 2)  # 自治州 / 地区 / 盟
            for unit in grandchildren:
                if unit.get("name", "").endswith("市"):
                    add(county_cities, strip_city(unit["name"]), 3)

    # 去掉和上级同名的县级市，避免重复
    dedup = lambda xs: sorted({x for x in xs if x}, key=lambda s: (-len(s), s))
    return {
        "source": SOURCE_NOTE,
        "generatedAt": date.today().isoformat(),
        "municipalities": dedup(municipalities),
        "prefectures": dedup(prefectures),
        "countyCities": dedup(county_cities),
    }


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", default=DEFAULT_OUT)
    parser.add_argument("--input", help="本地 pca-code.json，跳过下载")
    args = parser.parse_args()

    if args.input:
        provinces = json.loads(Path(args.input).read_text(encoding="utf-8"))
    else:
        provinces = download(SOURCE_URL)

    data = build(provinces)
    total = sum(len(data[k]) for k in ("municipalities", "prefectures", "countyCities"))
    out = Path(args.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

    print(f"已写入 {out}")
    print(f"  直辖市 {len(data['municipalities'])}，地级单位 {len(data['prefectures'])}，"
          f"县级市 {len(data['countyCities'])}，合计 {total}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
