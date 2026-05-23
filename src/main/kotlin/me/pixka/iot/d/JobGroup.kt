package me.pixka.iot.d

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.io.Serializable

@JsonIgnoreProperties(ignoreUnknown = true)
@Entity
@Table(name = "iot_jobgroup")
class JobGroup(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long = 0,
    var name: String? = null,
) : Serializable {
    override fun toString(): String = "JobGroup(id=$id, name=$name)"
}
