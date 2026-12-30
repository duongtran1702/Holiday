package atmin.aftersales.infrastructure;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AesGcmCryptoServiceTest {

    @Test
    void encryptsWithRandomIvAndDecryptsCorrectly() {
        AesGcmCryptoService crypto = new AesGcmCryptoService("unit-test-32-byte-secret-key-xyz");
        String plain = "Vietcombank - 0123456789 - NGUYEN VAN A";

        String enc1 = crypto.encrypt(plain);
        String enc2 = crypto.encrypt(plain);

        assertNotNull(enc1);
        assertTrue(enc1.startsWith("v1:"));
        assertNotEquals(enc1, enc2);
        assertFalse(enc1.contains("0123456789"));
        assertEquals(plain, crypto.decrypt(enc1));
        assertEquals(plain, crypto.decrypt(enc2));
        assertTrue(crypto.mask(enc1).endsWith("AN A"));
    }
}
