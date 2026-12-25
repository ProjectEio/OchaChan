package dev.ocha.core

import java.math.BigInteger
import java.security.MessageDigest

/**
 * Self-contained RFC 8032 Ed25519 signature verifier.
 * Zero external crypto dependencies; identical behavior across Android API 34+ and JVM.
 */
object Ed25519 {
    private val P = BigInteger.valueOf(2).pow(255) - BigInteger.valueOf(19)
    private val L = BigInteger.valueOf(2).pow(252) + BigInteger("27742317777372353535851937790883648493")
    private val D = (BigInteger.valueOf(-121665) * BigInteger.valueOf(121666).modInverse(P)).mod(P)
    private val SQRT_M1 = BigInteger.valueOf(2).modPow((P - BigInteger.ONE).shiftRight(2), P)
    private val P_PLUS_3_DIV_8 = (P + BigInteger.valueOf(3)).shiftRight(3)
    private val TWO = BigInteger.valueOf(2)
    private val BY = (BigInteger.valueOf(4) * BigInteger.valueOf(5).modInverse(P)).mod(P)
    private val BX = recoverX(BY, 0)!!
    private val BASE = Point(BX, BY, BigInteger.ONE, (BX * BY).mod(P))
    private val NEUTRAL = Point(BigInteger.ZERO, BigInteger.ONE, BigInteger.ONE, BigInteger.ZERO)

    private data class Point(val x: BigInteger, val y: BigInteger, val z: BigInteger, val t: BigInteger)

    fun verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean {
        if (publicKey.size != 32 || signature.size != 64) return false
        return try {
            val a = decodePoint(publicKey) ?: return false
            val rBytes = signature.copyOfRange(0, 32)
            val r = decodePoint(rBytes) ?: return false
            val s = decodeLE(signature.copyOfRange(32, 64))
            if (s < BigInteger.ZERO || s >= L) return false

            val md = MessageDigest.getInstance("SHA-512")
            md.update(rBytes)
            md.update(publicKey)
            md.update(message)
            val k = decodeLE(md.digest()).mod(L)

            val lhs = scalarMult(s, BASE)
            val rhs = pointAdd(r, scalarMult(k, a))
            pointEquals(lhs, rhs)
        } catch (_: Exception) {
            false
        }
    }

    private fun decodeLE(bytes: ByteArray): BigInteger {
        val rev = ByteArray(bytes.size)
        for (i in bytes.indices) rev[i] = bytes[bytes.size - 1 - i]
        return BigInteger(1, rev)
    }

    private fun recoverX(y: BigInteger, sign: Int): BigInteger? {
        if (y >= P) return null
        val y2 = y.multiply(y).mod(P)
        val u = y2.subtract(BigInteger.ONE).mod(P)
        val v = D.multiply(y2).add(BigInteger.ONE).mod(P)
        val vInv = v.modInverse(P)
        val x2 = u.multiply(vInv).mod(P)
        if (x2 == BigInteger.ZERO) {
            return if (sign == 1) null else BigInteger.ZERO
        }
        var x = x2.modPow(P_PLUS_3_DIV_8, P)
        if (x.multiply(x).subtract(x2).mod(P) != BigInteger.ZERO) {
            x = x.multiply(SQRT_M1).mod(P)
        }
        if (x.multiply(x).subtract(x2).mod(P) != BigInteger.ZERO) return null
        if (x.testBit(0) != (sign == 1)) {
            x = P.subtract(x)
        }
        return x
    }

    private fun decodePoint(bytes: ByteArray): Point? {
        val copy = bytes.copyOf()
        val sign = (copy[31].toInt() and 0x80) ushr 7
        copy[31] = (copy[31].toInt() and 0x7F).toByte()
        val y = decodeLE(copy)
        if (y >= P) return null
        val x = recoverX(y, sign) ?: return null
        return Point(x, y, BigInteger.ONE, x.multiply(y).mod(P))
    }

    private fun pointAdd(p: Point, q: Point): Point {
        val a = p.y.subtract(p.x).multiply(q.y.subtract(q.x)).mod(P)
        val b = p.y.add(p.x).multiply(q.y.add(q.x)).mod(P)
        val c = TWO.multiply(D).multiply(p.t).multiply(q.t).mod(P)
        val d = TWO.multiply(p.z).multiply(q.z).mod(P)
        val e = b.subtract(a).mod(P)
        val f = d.subtract(c).mod(P)
        val g = d.add(c).mod(P)
        val h = b.add(a).mod(P)
        return Point(
            x = e.multiply(f).mod(P),
            y = g.multiply(h).mod(P),
            z = f.multiply(g).mod(P),
            t = e.multiply(h).mod(P),
        )
    }

    private fun scalarMult(scalar: BigInteger, point: Point): Point {
        var result = NEUTRAL
        var addend = point
        var k = scalar
        while (k > BigInteger.ZERO) {
            if (k.testBit(0)) result = pointAdd(result, addend)
            addend = pointAdd(addend, addend)
            k = k.shiftRight(1)
        }
        return result
    }

    private fun pointEquals(p: Point, q: Point): Boolean {
        val lhsX = p.x.multiply(q.z).mod(P)
        val rhsX = q.x.multiply(p.z).mod(P)
        val lhsY = p.y.multiply(q.z).mod(P)
        val rhsY = q.y.multiply(p.z).mod(P)
        return lhsX == rhsX && lhsY == rhsY
    }
}
