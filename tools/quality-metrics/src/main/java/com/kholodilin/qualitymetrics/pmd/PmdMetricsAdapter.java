package com.kholodilin.qualitymetrics.pmd;

import com.kholodilin.qualitymetrics.model.MetricStatus;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import net.sourceforge.pmd.lang.LanguageProcessor;
import net.sourceforge.pmd.lang.LanguageProcessorRegistry;
import net.sourceforge.pmd.lang.LanguagePropertyBundle;
import net.sourceforge.pmd.lang.ast.Parser;
import net.sourceforge.pmd.lang.ast.RootNode;
import net.sourceforge.pmd.lang.ast.SemanticErrorReporter;
import net.sourceforge.pmd.lang.document.FileId;
import net.sourceforge.pmd.lang.document.TextDocument;
import net.sourceforge.pmd.lang.java.JavaLanguageModule;
import net.sourceforge.pmd.lang.java.ast.ASTCompactConstructorDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTCompilationUnit;
import net.sourceforge.pmd.lang.java.ast.ASTConstructorDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTExecutableDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTMethodDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTTypeDeclaration;
import net.sourceforge.pmd.lang.java.metrics.JavaMetrics;
import net.sourceforge.pmd.lang.metrics.MetricOptions;
import net.sourceforge.pmd.lang.metrics.MetricsUtil;

/**
 * Official PMD Metrics API adapter (CYCLO, COGNITIVE, WMC, NCSS) over production sources. Does not
 * invent complexity algorithms or scrape pmd.xml messages.
 */
public final class PmdMetricsAdapter {
  public record MethodMetric(
      String path,
      int line,
      String owner,
      String signature,
      String kind,
      Integer cyclo,
      Integer cognitive,
      MetricStatus status,
      String reason) {}

  public record TypeMetric(
      String path, int line, String name, Integer wmc, MetricStatus status, String reason) {}

  public record ModuleMetrics(
      MetricStatus status,
      String reason,
      int files,
      int types,
      int methods,
      int constructors,
      Integer maxCyclo,
      Integer maxCognitive,
      Integer maxWmc,
      Integer ncss,
      List<MethodMetric> methodMetrics,
      List<TypeMetric> typeMetrics,
      List<String> unsupported) {}

  public ModuleMetrics analyze(Path srcMainJava) {
    if (srcMainJava == null || !Files.isDirectory(srcMainJava)) {
      return emptyError("missing production sources: " + srcMainJava);
    }
    List<Path> files;
    try (Stream<Path> walk = Files.walk(srcMainJava)) {
      files =
          walk.filter(p -> p.toString().endsWith(".java"))
              .sorted(Comparator.comparing(Path::toString))
              .toList();
    } catch (Exception e) {
      return emptyError("cannot walk sources: " + e.getMessage());
    }
    if (files.isEmpty()) {
      return new ModuleMetrics(
          MetricStatus.NO_ELEMENTS,
          "no Java production sources",
          0,
          0,
          0,
          0,
          null,
          null,
          null,
          null,
          List.of(),
          List.of(),
          List.of());
    }

    JavaLanguageModule javaLang = JavaLanguageModule.getInstance();
    LanguagePropertyBundle props = javaLang.newPropertyBundle();
    // Prefer Java 25 when available; otherwise latest supported by this PMD release.
    if (javaLang.hasVersion("25")) {
      props.setLanguageVersion("25");
    } else {
      props.setLanguageVersion(javaLang.getLatestVersion().getVersion());
    }

    List<MethodMetric> methods = new ArrayList<>();
    List<TypeMetric> types = new ArrayList<>();
    List<String> unsupported = new ArrayList<>();
    int ncssSum = 0;
    int methodCount = 0;
    int ctorCount = 0;

    try (LanguageProcessor processor = javaLang.createProcessor(props);
        LanguageProcessorRegistry registry = LanguageProcessorRegistry.singleton(processor)) {
      Parser parser = processor.services().getParser();
      for (Path file : files) {
        String rel = srcMainJava.relativize(file).toString().replace('\\', '/');
        try {
          String source = Files.readString(file, StandardCharsets.UTF_8);
          TextDocument document =
              TextDocument.readOnlyString(
                  source, FileId.fromPathLikeString(rel), props.getLanguageVersion());
          Parser.ParserTask task =
              new Parser.ParserTask(document, SemanticErrorReporter.noop(), registry);
          RootNode root = parser.parse(task);
          if (!(root instanceof ASTCompilationUnit cu)) {
            unsupported.add(rel + ": root is not compilation unit");
            continue;
          }
          if (JavaMetrics.NCSS.supports(cu)) {
            ncssSum += MetricsUtil.computeMetric(JavaMetrics.NCSS, cu).intValue();
          } else {
            unsupported.add(rel + ": NCSS unsupported on compilation unit");
          }
          for (ASTTypeDeclaration type : cu.descendants(ASTTypeDeclaration.class).toList()) {
            String typeName = type.getSimpleName();
            Integer wmc = null;
            MetricStatus typeStatus = MetricStatus.MEASURED;
            String typeReason = null;
            if (JavaMetrics.WEIGHED_METHOD_COUNT.supports(type)) {
              wmc =
                  MetricsUtil.computeMetric(JavaMetrics.WEIGHED_METHOD_COUNT, type).intValue();
            } else {
              typeStatus = MetricStatus.UNSUPPORTED;
              typeReason = "WMC unsupported for " + type.getClass().getSimpleName();
              unsupported.add(rel + ":" + type.getBeginLine() + " " + typeReason);
            }
            types.add(
                new TypeMetric(rel, type.getBeginLine(), typeName, wmc, typeStatus, typeReason));

            for (ASTMethodDeclaration method :
                type.descendants(ASTMethodDeclaration.class)
                    .filter(m -> m.getEnclosingType() == type)
                    .toList()) {
              methodCount++;
              methods.add(measureExecutable(rel, typeName, method, "method"));
            }
            for (ASTConstructorDeclaration ctor :
                type.descendants(ASTConstructorDeclaration.class)
                    .filter(c -> c.getEnclosingType() == type)
                    .toList()) {
              ctorCount++;
              methods.add(measureExecutable(rel, typeName, ctor, "constructor"));
            }
            for (ASTCompactConstructorDeclaration compact :
                type.descendants(ASTCompactConstructorDeclaration.class)
                    .filter(c -> c.getEnclosingType() == type)
                    .toList()) {
              ctorCount++;
              methods.add(measureCompact(rel, typeName, compact));
            }
          }
        } catch (Exception e) {
          return emptyError("parse/processing failure for " + rel + ": " + e.getMessage());
        }
      }
    } catch (Exception e) {
      return emptyError("PMD processor failure: " + e.getMessage());
    }

    Integer maxCyclo =
        methods.stream()
            .map(MethodMetric::cyclo)
            .filter(Objects::nonNull)
            .max(Integer::compareTo)
            .orElse(null);
    Integer maxCognitive =
        methods.stream()
            .map(MethodMetric::cognitive)
            .filter(Objects::nonNull)
            .max(Integer::compareTo)
            .orElse(null);
    Integer maxWmc =
        types.stream()
            .map(TypeMetric::wmc)
            .filter(Objects::nonNull)
            .max(Integer::compareTo)
            .orElse(null);

    return new ModuleMetrics(
        MetricStatus.MEASURED,
        null,
        files.size(),
        types.size(),
        methodCount,
        ctorCount,
        maxCyclo,
        maxCognitive,
        maxWmc,
        ncssSum,
        List.copyOf(methods),
        List.copyOf(types),
        List.copyOf(unsupported));
  }

  private static MethodMetric measureExecutable(
      String path, String owner, ASTExecutableDeclaration node, String kind) {
    Integer cyclo = null;
    Integer cognitive = null;
    MetricStatus status = MetricStatus.MEASURED;
    String reason = null;
    if (JavaMetrics.CYCLO.supports(node)) {
      cyclo = MetricsUtil.computeMetric(JavaMetrics.CYCLO, node, MetricOptions.emptyOptions()).intValue();
    } else {
      status = MetricStatus.UNSUPPORTED;
      reason = "CYCLO unsupported for " + node.getClass().getSimpleName();
    }
    if (JavaMetrics.COGNITIVE_COMPLEXITY.supports(node)) {
      cognitive =
          MetricsUtil.computeMetric(
                  JavaMetrics.COGNITIVE_COMPLEXITY, node, MetricOptions.emptyOptions())
              .intValue();
    } else {
      status = MetricStatus.UNSUPPORTED;
      reason =
          (reason == null ? "" : reason + "; ")
              + "COGNITIVE unsupported for "
              + node.getClass().getSimpleName();
    }
    return new MethodMetric(
        path,
        node.getBeginLine(),
        owner,
        node.getName() + "/" + node.getArity(),
        kind,
        cyclo,
        cognitive,
        status,
        reason);
  }

  private static MethodMetric measureCompact(
      String path, String owner, ASTCompactConstructorDeclaration compact) {
    // Compact record constructors are not ASTExecutableDeclaration in PMD 7.17.
    // Keep them in the inventory with an explicit unsupported reason (never treat as cyclo=0).
    boolean cycloOk = JavaMetrics.CYCLO.supports(compact);
    boolean cognitiveOk = JavaMetrics.COGNITIVE_COMPLEXITY.supports(compact);
    Integer cyclo = null;
    Integer cognitive = null;
    if (cycloOk) {
      ASTExecutableDeclaration asExec = JavaMetrics.CYCLO.castIfSupported(compact);
      if (asExec != null) {
        cyclo =
            MetricsUtil.computeMetric(JavaMetrics.CYCLO, asExec, MetricOptions.emptyOptions())
                .intValue();
      } else {
        cycloOk = false;
      }
    }
    if (cognitiveOk) {
      ASTExecutableDeclaration asExec =
          JavaMetrics.COGNITIVE_COMPLEXITY.castIfSupported(compact);
      if (asExec != null) {
        cognitive =
            MetricsUtil.computeMetric(
                    JavaMetrics.COGNITIVE_COMPLEXITY, asExec, MetricOptions.emptyOptions())
                .intValue();
      } else {
        cognitiveOk = false;
      }
    }
    MetricStatus status = cycloOk && cognitiveOk ? MetricStatus.MEASURED : MetricStatus.UNSUPPORTED;
    String reason =
        status == MetricStatus.MEASURED
            ? null
            : "compact record constructor unsupported by PMD CYCLO/COGNITIVE metrics";
    return new MethodMetric(
        path,
        compact.getBeginLine(),
        owner,
        "<compact-init>@" + compact.getBeginLine(),
        "constructor",
        cyclo,
        cognitive,
        status,
        reason);
  }

  private static ModuleMetrics emptyError(String reason) {
    return new ModuleMetrics(
        MetricStatus.ERROR,
        reason,
        0,
        0,
        0,
        0,
        null,
        null,
        null,
        null,
        List.of(),
        List.of(),
        List.of(reason));
  }
}
