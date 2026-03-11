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
import io.kojan.mbici.model.Plan;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.MessageFormat;
import java.util.ArrayDeque;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

@Command(
        name = "git",
        description = "Mass git operations on remote repositories.",
        mixinStandardHelpOptions = true,
        versionProvider = Main.class)
public class GitCommand extends AbstractCommand {
    private static final int GIT_TIMEOUT = 300;

    @Option(
            names = {"clone"},
            description = "Clone remote repositories.")
    private URI clonePrefix;

    @Option(
            names = {"fetch"},
            description = "Fetch updates.")
    private boolean fetch;

    static record ComponentProcess(String component, Process process) {
        private ComponentProcess waitForProcess() throws InterruptedException {
            process.waitFor();
            return this;
        }
    }

    private ComponentProcess cloneComponent(String component, String scm) throws IOException {
        return new ComponentProcess(
                component,
                new ProcessBuilder(
                                "git",
                                "-C",
                                scm,
                                "clone",
                                clonePrefix.resolve(component).toString())
                        .start());
    }

    private ComponentProcess fetchComponent(String component, String scm) throws IOException {
        return new ComponentProcess(
                component,
                new ProcessBuilder("git", "-C", Path.of(scm, component).toString(), "fetch")
                        .start());
    }

    @Override
    public Integer call() throws Exception {
        Workspace ws = Workspace.findOrAbort();
        WorkspaceConfig c = ws.getConfig();
        info("Using workspace at " + ws.getWorkspaceDir());

        Path yamlPath = ws.getWorkspaceDir().resolve("mbi.yaml");
        YamlConf yaml = YamlConf.load(yamlPath);
        yaml.getPlan().writeToXML(c.getPlanPath());
        yaml.getPlatform().writeToXML(c.getPlatformPath());

        Plan plan = Plan.readFromXML(c.getPlanPath());
        Set<String> components = new LinkedHashSet<>();
        for (Phase phase : plan.getPhases()) {
            for (String component : phase.getComponents()) {
                components.add(component);
            }
        }

        var executor = Executors.newFixedThreadPool(4);
        var tasks = new ArrayDeque<Future<ComponentProcess>>();

        if (clonePrefix != null) {
            Files.createDirectories(c.getScmDir());
            for (String component : components) {
                System.out.println(MessageFormat.format("cloning {0}", component));
                ComponentProcess cp = cloneComponent(component, c.getScmDir().toString());
                tasks.addLast(executor.submit(() -> cp.waitForProcess()));
                Thread.sleep(GIT_TIMEOUT);
            }

            for (Future<ComponentProcess> task = null; (task = tasks.pollFirst()) != null; ) {
                ComponentProcess cp = task.get();
                if (cp.process().waitFor() != 0) {
                    System.out.println(
                            MessageFormat.format(
                                    "cloning {0} exited with {1}, resubmitting:",
                                    cp.component(), cp.process().waitFor()));
                    String output =
                            new String(
                                    cp.process().getErrorStream().readAllBytes(),
                                    StandardCharsets.UTF_8);
                    for (String line : output.split(System.lineSeparator())) {
                        System.out.println("\t" + line);
                    }
                    ComponentProcess resubmit =
                            cloneComponent(cp.component(), c.getScmDir().toString());
                    tasks.push(executor.submit(() -> resubmit.waitForProcess()));
                } else {
                    System.out.println(MessageFormat.format("cloned {0}", cp.component()));
                }
            }
        }

        if (fetch) {
            Files.createDirectories(c.getScmDir());
            for (String component : components) {
                System.out.println(MessageFormat.format("fetching {0}", component));
                ComponentProcess cp = fetchComponent(component, c.getScmDir().toString());
                tasks.addLast(executor.submit(() -> cp.waitForProcess()));
                Thread.sleep(GIT_TIMEOUT);
            }

            for (Future<ComponentProcess> task = null; (task = tasks.pollFirst()) != null; ) {
                ComponentProcess cp = task.get();
                if (cp.process().waitFor() != 0) {
                    System.out.println(
                            MessageFormat.format(
                                    "fetching {0} exited with {1}, resubmitting:",
                                    cp.component(), cp.process().waitFor()));
                    String output =
                            new String(
                                    cp.process().getErrorStream().readAllBytes(),
                                    StandardCharsets.UTF_8);
                    for (String line : output.split(System.lineSeparator())) {
                        System.out.println("\t" + line);
                    }
                    ComponentProcess resubmit =
                            fetchComponent(cp.component(), c.getScmDir().toString());
                    tasks.push(executor.submit(() -> resubmit.waitForProcess()));
                } else {
                    System.out.println(MessageFormat.format("fetched {0}", cp.component()));
                }
            }
        }

        return 0;
    }
}
