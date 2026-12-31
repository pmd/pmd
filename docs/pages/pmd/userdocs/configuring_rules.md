---
title: Configuring rules
short_title: Configuring rules
keywords: [property, properties, message, priority]
tags: [userdocs, getting_started]
summary: "Learn how to configure your rules directly from the ruleset XML."
last_updated: January 2027 (7.32.0)
permalink: pmd_userdocs_configuring_rules.html
author: Hooper Bloob <hooperbloob@users.sourceforge.net>, Romain Pelisse <rpelisse@users.sourceforge.net>, Clément Fournier <clement.fournier76@gmail.com>
---

## Message and priority overriding

You can change a rule's **message** by specifying a `message`
attribute on the rule element. This will override the previous
value and change the message the rule will print on the report.

Similarly, the **priority** of a rule can be changed via a nested
element. Using priority, you can deactivate some rules based on a
minimum priority threshold (set using the `--minimum-priority` CLI option).
Priority in the ruleset is an integer ranging from 1 to 5, with 1 being the highest
priority. On the command line, you can either use the integer or the following values:

| Priority | --minimum-priority value |
|----------|--------------------------|
| 1        | High                     |
| 2        | Medium_High              |
| 3        | Medium                   |
| 4        | Medium_Low               |
| 5        | Low                      |

Putting things together, the following rule reference lowers the priority
of EmptyCatchBlock to 5 ("Low"), such that e.g. using the `--minimum-priority=Medium_Low` CLI parameters
will cause the rule to be ignored.

```xml
<rule ref="category/java/errorprone.xml/EmptyCatchBlock"
      message="Empty catch blocks should be avoided" >
      <priority>5</priority>
</rule>
```


## Rule properties

Properties make it easy to customise the behaviour of a rule directly from the xml. They come in several types,
which correspond to the type of their values. For example, NPathComplexity declares a property "reportLevel",
with an integer value type, and which corresponds to the threshold at or above which a method will be reported.
If you believe that its default value of 200 is too high, you could lower it to e.g. 150 in the following way:

```xml
<rule ref="category/java/design.xml/NPathComplexity">
    <properties>
        <property name="reportLevel">
              <value>150</value>
        </property>
    </properties>
</rule>
```

Properties are assigned a value with a `property` element, which should mention the name of a property as an
attribute. The value of the property can be specified either in the content of the element, like above, or
in the `value` attribute, e.g.

```xml
<property name="reportLevel" value="150"/>
```

All property assignments must be enclosed in a `properties` element, which is itself inside a `rule` element.

> [!TIP]
> The properties of a rule are documented with the rule, e.g. [here](pmd_rules_java_design.html#npathcomplexity)
for NPathComplexity. Note that **assigning a value to a property that does not exist throws an error!**

Some properties take multiple values (a list), in which case you can provide them all by delimiting them with
a comma (','), e.g.
```xml
<property name="legalCollectionTypes"
          value="java.util.ArrayList,java.util.Vector,java.util.HashMap"/>
```

These properties are referred to as **multivalued properties** in this documentation.

### Customizing Java naming conventions

This example sets a minimum length of three characters and uses different patterns for classes
(`OrderItem`), fields and local variables (`itemCount`), and constants (`MAX_ITEMS`).
Save the ruleset as `naming.xml` and run `pmd check -d src/main/java -R naming.xml`.

```xml
<?xml version="1.0"?>
<ruleset name="Java naming conventions"
         xmlns="http://pmd.sourceforge.net/ruleset/2.0.0">
    <description>Check the length and case of Java names.</description>

    <rule ref="category/java/codestyle.xml/ClassNamingConventions">
        <properties>
            <property name="classPattern" value="[A-Z][a-zA-Z0-9]{2,}"/>
        </properties>
    </rule>
    <rule ref="category/java/codestyle.xml/FieldNamingConventions">
        <properties>
            <property name="defaultFieldPattern" value="[a-z][a-zA-Z0-9]{2,}"/>
            <property name="finalFieldPattern" value="[a-z][a-zA-Z0-9]{2,}"/>
            <property name="staticFieldPattern" value="[a-z][a-zA-Z0-9]{2,}"/>
            <property name="constantPattern" value="[A-Z][A-Z0-9_]{2,}"/>
            <property name="publicConstantPattern" value="[A-Z][A-Z0-9_]{2,}"/>
        </properties>
    </rule>
    <rule ref="category/java/codestyle.xml/LocalVariableNamingConventions">
        <properties>
            <property name="localVarPattern" value="[a-z][a-zA-Z0-9]{2,}"/>
            <property name="finalVarPattern" value="[a-z][a-zA-Z0-9]{2,}"/>
        </properties>
    </rule>
</ruleset>
```

PMD matches the entire name. The first character must be a letter, and `{2,}` requires at least two more
characters. To allow a two-letter local variable like `id`, change `{2,}` to `{1,}` in both local variable patterns.

* {% rule java/codestyle/ClassNamingConventions %} uses `classPattern` for ordinary concrete classes and records.
  Their names must start with an uppercase letter. Utility classes, test classes and interfaces keep their defaults.
* {% rule java/codestyle/FieldNamingConventions %} uses `publicConstantPattern` for public `static final` fields
  and `constantPattern` for other `static final` fields. Both allow only uppercase letters, digits and underscores.
* {% rule java/codestyle/LocalVariableNamingConventions %} checks `final` and non-final local variables separately.
  Both use the same pattern as non-constant fields, a lowercase letter followed by letters or digits.
