package me.pixka.iot.d

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import java.io.Serializable

/** Firmware binary metadata (ported from fw/update Fw entity). */
@JsonIgnoreProperties(ignoreUnknown = true)
@Entity
@Table(name = "iot_fw_release")
class FwRelease(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long = 0,
    var ver: Int? = null,
    /** Full path to firmware file on disk. */
    var name: String? = null,
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "app_id")
    var app: FwApp? = null,
    @Column(insertable = false, updatable = false)
    var app_id: Long? = null,
    /** MD5 checksum (hex uppercase). */
    var crc: String? = null,
) : Serializable {
    override fun toString(): String = "${app?.name} ${ver}"
}
