/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.mockatcha.gwt.rebind;

import com.google.gwt.core.ext.Generator;
import com.google.gwt.core.ext.GeneratorContext;
import com.google.gwt.core.ext.TreeLogger;
import com.google.gwt.core.ext.UnableToCompleteException;
import com.google.gwt.core.ext.typeinfo.JClassType;
import com.google.gwt.core.ext.typeinfo.TypeOracle;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;

/**
 * Lists, while GWT compiles, every class Mockatcha's annotation processor wrote for the program.
 *
 * <p>The processor sees one compilation at a time, and an incremental compile shows it only the
 * files that changed, so it cannot write a complete list itself. GWT compiles the whole program, so
 * the list is made here: {@code GWT.create(GeneratedIndex.class)} returns an index holding one
 * instance of each concrete {@code GeneratedSupport} on GWT's source path.
 */
public final class GeneratedIndexGenerator extends Generator {

  private static final String SUPPORT = "io.instanto.mockatcha.internal.GeneratedSupport";

  @Override
  public String generate(TreeLogger logger, GeneratorContext context, String typeName)
      throws UnableToCompleteException {
    TypeOracle oracle = context.getTypeOracle();
    JClassType requested = oracle.findType(typeName);
    JClassType support = oracle.findType(SUPPORT);
    if (requested == null || support == null) {
      logger.log(TreeLogger.ERROR, "Mockatcha's GWT module cannot find " + typeName + " or " + SUPPORT);
      throw new UnableToCompleteException();
    }
    String packageName = requested.getPackage().getName();
    String className = requested.getSimpleSourceName() + "_Generated";
    PrintWriter out = context.tryCreate(logger, packageName, className);
    if (out == null) {
      return packageName + "." + className;
    }
    List<String> implementations = new ArrayList<>();
    for (JClassType type : support.getSubtypes()) {
      if (type.isClass() != null
          && !type.isAbstract()
          && type.isPublic()
          && type.isDefaultInstantiable()
          && !type.isMemberType()) {
        implementations.add(type.getQualifiedSourceName());
      }
    }
    implementations.sort(String::compareTo);
    out.println("package " + packageName + ";");
    out.println();
    out.println("public final class " + className + " implements " + requested.getQualifiedSourceName() + " {");
    out.println("  @Override");
    out.println("  public " + SUPPORT + "[] all() {");
    out.println("    return new " + SUPPORT + "[] {");
    for (String implementation : implementations) {
      out.println("      new " + implementation + "(),");
    }
    out.println("    };");
    out.println("  }");
    out.println("}");
    context.commit(logger, out);
    logger.log(
        TreeLogger.DEBUG, "Mockatcha indexed " + implementations.size() + " generated classes");
    return packageName + "." + className;
  }
}
