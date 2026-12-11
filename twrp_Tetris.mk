# OrangeFox/TWRP recovery product for CMF Phone 1 (Tetris).
$(call inherit-product, vendor/twrp/config/common.mk)
$(call inherit-product, device/nothing/Tetris/device-Tetris.mk)

PRODUCT_DEVICE := Tetris
PRODUCT_NAME := twrp_Tetris
PRODUCT_BRAND := Nothing
PRODUCT_MODEL := CMF Phone 1
PRODUCT_MANUFACTURER := Nothing
