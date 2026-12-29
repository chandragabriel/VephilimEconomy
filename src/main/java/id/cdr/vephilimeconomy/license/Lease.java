package id.cdr.vephilimeconomy.license;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.util.*;

final class Lease {
    static long verify(String token, String pub, String hash, String id, String nonce, long now)
            throws GeneralSecurityException {
        String[] fields = token.split("[|]", -1);
        if (fields.length != 7 || !fields[0].equals("CVE1") || !fields[1].equals(hash)
                || !fields[2].equals(id) || !fields[3].matches("[0-9a-f]{32}")
                || (nonce != null && !fields[3].equals(nonce))
                || !fields[4].matches("[0-9]{1,11}") || !fields[5].matches("[0-9]{1,11}")
                || !fields[6].matches("[0-9a-f]{128}") || !pub.matches("[A-Za-z0-9_-]{43}"))
            throw new SignatureException();
        long start = Long.parseLong(fields[4]), end = Long.parseLong(fields[5]);
        if (start > now + 120 || end <= now || end <= start || end - start > 259200)
            throw new SignatureException();
        HexFormat hex = HexFormat.of();
        byte[] der = hex.parseHex("302a300506032b6570032100" + hex.formatHex(Base64.getUrlDecoder().decode(pub)));
        Signature verifier = Signature.getInstance("Ed25519");
        verifier.initVerify(KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(der)));
        verifier.update(token.substring(0, token.lastIndexOf('|')).getBytes(StandardCharsets.UTF_8));
        if (!verifier.verify(hex.parseHex(fields[6]))) throw new SignatureException();
        return end;
    }
}
