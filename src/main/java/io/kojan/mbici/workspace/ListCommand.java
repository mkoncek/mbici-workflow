/*-
 * Copyright (c) 2026 Red Hat, Inc.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.kojan.mbici.workspace;

import io.kojan.mbici.AbstractCommand;
import io.kojan.mbici.Main;
import io.kojan.mbici.model.Phase;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

@Command(
        name = "list",
        description = "List phases, platform packages or components in a shell-friendly syntax.",
        mixinStandardHelpOptions = true,
        versionProvider = Main.class)
public class ListCommand extends AbstractCommand {

    @Option(
            names = {"--platform-packages"},
            description = "List platform packages.")
    private boolean platformPackages;

    @Option(
            names = {"--test-platform-packages"},
            description = "List test platform packages.")
    private boolean testPlatformPackages;

    @Option(
            names = {"--phases"},
            description = "List build phases.")
    private boolean phases;

    @Option(
            names = {"-c", "--components"},
            arity = "0..1",
            fallbackValue = ".*",
            description =
                    "List all components, or components belonging to phases matching the pattern.")
    private Pattern pattern;

    @Override
    public Integer call() throws Exception {

        Workspace ws = Workspace.findOrAbort();
        Path yamlPath = ws.getWorkspaceDir().resolve("mbi.yaml");
        YamlConf yaml = YamlConf.load(yamlPath);
        info("Using workspace at " + ws.getWorkspaceDir());

        if (platformPackages) {
            System.out.println(
                    yaml.getPlatform().getPackages().stream().collect(Collectors.joining(" ")));
        }

        if (testPlatformPackages) {
            System.out.println(
                    yaml.getTestPlatform().getPackages().stream().collect(Collectors.joining(" ")));
        }

        if (phases) {
            System.out.println(
                    yaml.getPlan().getPhases().stream()
                            .map(Phase::getName)
                            .collect(Collectors.joining(" ")));
        }

        if (pattern != null) {
            Set<String> allComponents = new TreeSet<>();
            for (Phase phase : yaml.getPlan().getPhases()) {
                if (pattern.matcher(phase.getName()).matches()) {
                    allComponents.addAll(phase.getComponents());
                }
            }

            if (!allComponents.isEmpty()) {
                System.out.println(allComponents.stream().collect(Collectors.joining(" ")));
            }
        }

        return 0;
    }
}
