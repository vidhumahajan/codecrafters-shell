private static String readInput() throws Exception {
    System.out.print("$ ");
    System.out.flush();

    StringBuilder input = new StringBuilder();

    while (true) {
        int value = System.in.read();

        if (value == -1) {
            return null;
        }

        char ch = (char) value;

        if (ch == '\n' || ch == '\r') {
            System.out.println();
            return input.toString();
        }

        if (ch == '\t') {
            String current = input.toString();
            String completion = findBuiltinCompletion(current);

            if (completion != null) {
                String remaining =
                        completion.substring(current.length()) + " ";

                input.append(remaining);
                System.out.print(remaining);
            } else {
                System.out.print('\u0007');
            }

            System.out.flush();
            continue;
        }

        if (ch == 127 || ch == '\b') {
            if (input.length() > 0) {
                input.deleteCharAt(input.length() - 1);
                System.out.print("\b \b");
                System.out.flush();
            }

            continue;
        }

        input.append(ch);
        System.out.print(ch);
        System.out.flush();
    }
}

private static String findBuiltinCompletion(String input) {
    if (input.contains(" ")) {
        return null;
    }

    if ("echo".startsWith(input)) {
        return "echo";
    }

    if ("exit".startsWith(input)) {
        return "exit";
    }

    return null;
}