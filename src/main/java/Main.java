private static List<String> findFilenameCompletions(String prefix) {
    Set<String> matches = new TreeSet<>();

    int lastSlash = prefix.lastIndexOf('/');
    String directoryPath;
    String filePrefix;
    String displayedPath;

    if (lastSlash >= 0) {
        directoryPath = prefix.substring(0, lastSlash + 1);
        filePrefix = prefix.substring(lastSlash + 1);
        displayedPath = directoryPath;
    } else {
        directoryPath = ".";
        filePrefix = prefix;
        displayedPath = "";
    }

    File directory = new File(directoryPath);
    File[] entries = directory.listFiles();

    if (entries == null) {
        return new ArrayList<>();
    }

    for (File entry : entries) {
        String name = entry.getName();

        if (name.startsWith(filePrefix)) {
            String completion = displayedPath + name;

            if (entry.isDirectory()) {
                completion += "/";
            }

            matches.add(completion);
        }
    }

    return new ArrayList<>(matches);
}