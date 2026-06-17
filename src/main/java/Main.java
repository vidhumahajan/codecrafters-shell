private static String findBuiltinCompletion(String input) {
    if (input.contains(" ")) {
        return null;
    }

    List<String> matches = new ArrayList<>();

    for (String builtin : BUILTINS) {
        if (builtin.startsWith(input)) {
            matches.add(builtin);
        }
    }

    String pathValue = System.getenv("PATH");

    if (pathValue != null) {
        String[] directories = pathValue.split(File.pathSeparator);

        for (String directory : directories) {
            File folder = new File(directory);
            File[] files = folder.listFiles();

            if (files == null) {
                continue;
            }

            for (File file : files) {
                String fileName = file.getName();

                if (file.isFile()
                        && file.canExecute()
                        && fileName.startsWith(input)
                        && !matches.contains(fileName)) {
                    matches.add(fileName);
                }
            }
        }
    }

    if (matches.size() == 1) {
        return matches.get(0);
    }

    return null;
}