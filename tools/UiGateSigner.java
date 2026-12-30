import java.util.ArrayList;
import java.util.List;

/** Host-side bridge for temporary QA APK signing through the SDK apksigner jar. */
public final class UiGateSigner {
    private UiGateSigner() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 7) {
            throw new IllegalArgumentException(
                    "expected: java apksigner.jar key alias passphrase input output");
        }
        String java = args[0];
        String signer = args[1];
        String key = args[2];
        String alias = args[3];
        String passphrase = args[4];
        String input = args[5];
        String output = args[6];
        List<String> command = new ArrayList<>();
        command.add(java);
        command.add("-jar");
        command.add(signer);
        command.add("sign");
        command.add("--ks");
        command.add(key);
        command.add("--ks-key-alias");
        command.add(alias);
        command.add("--ks-pass");
        command.add("pass:" + passphrase);
        command.add("--key-pass");
        command.add("pass:" + passphrase);
        command.add("--out");
        command.add(output);
        command.add(input);
        Process process = new ProcessBuilder(command).inheritIO().start();
        int status = process.waitFor();
        if (status != 0) {
            System.exit(status);
        }
    }
}
