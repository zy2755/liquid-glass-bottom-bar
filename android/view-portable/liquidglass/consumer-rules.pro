# 本库对 framework 类做反射（ViewGroup.drawChild，protected 成员，非 hidden API）。
# framework 类不会被混淆，所以这里不需要 -keep 规则；
# 唯一要注意的是宿主若开启了 R8 full mode，本库自身的类名无需保留。
#
# 若宿主把 LiquidGlassBarLayout 放在 XML 里使用，AGP 会自动保留其构造函数，
# 无需额外规则。
