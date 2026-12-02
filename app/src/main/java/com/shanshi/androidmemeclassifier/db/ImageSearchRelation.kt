package com.shanshi.androidmemeclassifier.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "image_search_relation",
    indices = [
        Index(value = ["file_path"], unique = true),
        Index(value = ["meme_type"]),
        Index(value = ["delete_flag"])
    ]
)
data class ImageSearchRelation(
    /** 自增主键 */
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    /** 图片唯一键：ContentURI（MediaStore 或 SAF document URI） */
    @ColumnInfo(name = "file_path")
    val filePath: String,
    /** 表情包类型：STATIC / GIF */
    @ColumnInfo(name = "meme_type", defaultValue = "''")
    val memeType: String = "",
    /** 表情包风格：多个风格用英文逗号拼接，如 动物,人物 */
    @ColumnInfo(name = "meme_style", defaultValue = "''")
    val memeStyle: String = "",
    /** OCR 识别出的图片文字（机器产生，可随模型升级重刷） */
    @ColumnInfo(name = "ocr_text", defaultValue = "''")
    val ocrText: String = "",
    /** 手动维护的搜索关键词 */
    @ColumnInfo(name = "keyword", defaultValue = "''")
    val keyword: String = "",
    /** 记录创建时间：epoch 毫秒 */
    @ColumnInfo(name = "create_time", defaultValue = "0")
    val createTime: Long = 0,
    /** 记录最近更新时间：epoch 毫秒，DAO 统一维护 */
    @ColumnInfo(name = "update_time", defaultValue = "0")
    val updateTime: Long = 0,
    /** 逻辑删除标记：0 正常 / 1 已删除 */
    @ColumnInfo(name = "delete_flag", defaultValue = "0")
    val deleteFlag: Int = 0
)
