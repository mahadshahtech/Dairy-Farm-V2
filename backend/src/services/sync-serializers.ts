import type {
  BreedingEvent,
  CareActivity,
  CareActivityLine,
  Cattle,
  Customer,
  CustomerPayment,
  Expense,
  ExpenseCategory,
  FeedConsumption,
  FeedType,
  HealthEvent,
  InventoryCategory,
  InventoryItem,
  InventoryMovement,
  MilkProduction,
  MilkSale,
  SyncProbe,
} from "../db/schema/index.js";
import { money2, volume3 } from "../lib/money.js";

export function serializeProbe(row: SyncProbe) {
  return {
    id: row.id,
    farmId: row.farmId,
    title: row.title,
    body: row.body,
    version: row.version,
    createdBy: row.createdBy,
    updatedBy: row.updatedBy,
    createdAt: row.createdAt.toISOString(),
    updatedAt: row.updatedAt.toISOString(),
    deletedAt: row.deletedAt?.toISOString() ?? null,
  };
}

export function serializeCustomer(row: Customer) {
  return {
    id: row.id,
    farmId: row.farmId,
    name: row.name,
    phone: row.phone,
    address: row.address,
    notes: row.notes,
    status: row.status,
    defaultMilkRate: row.defaultMilkRate
      ? money2(row.defaultMilkRate)
      : null,
    version: row.version,
    createdBy: row.createdBy,
    updatedBy: row.updatedBy,
    createdAt: row.createdAt.toISOString(),
    updatedAt: row.updatedAt.toISOString(),
    deletedAt: row.deletedAt?.toISOString() ?? null,
  };
}

export function serializeMilkSale(row: MilkSale) {
  return {
    id: row.id,
    farmId: row.farmId,
    customerId: row.customerId,
    saleDate: row.saleDate,
    litres: volume3(row.litres),
    rate: money2(row.rate),
    amount: money2(row.amount),
    saleType: row.saleType,
    notes: row.notes,
    version: row.version,
    createdBy: row.createdBy,
    updatedBy: row.updatedBy,
    createdAt: row.createdAt.toISOString(),
    updatedAt: row.updatedAt.toISOString(),
    voidedAt: row.voidedAt?.toISOString() ?? null,
    deletedAt: row.deletedAt?.toISOString() ?? null,
  };
}

export function serializePayment(row: CustomerPayment) {
  return {
    id: row.id,
    farmId: row.farmId,
    customerId: row.customerId,
    milkSaleId: row.milkSaleId,
    paidOn: row.paidOn,
    amount: money2(row.amount),
    method: row.method,
    notes: row.notes,
    version: row.version,
    createdBy: row.createdBy,
    updatedBy: row.updatedBy,
    createdAt: row.createdAt.toISOString(),
    updatedAt: row.updatedAt.toISOString(),
    voidedAt: row.voidedAt?.toISOString() ?? null,
    deletedAt: row.deletedAt?.toISOString() ?? null,
  };
}

export function serializeExpenseCategory(row: ExpenseCategory) {
  return {
    id: row.id,
    farmId: row.farmId,
    name: row.name,
    sortOrder: row.sortOrder,
    isSystemDefault: row.isSystemDefault,
    status: row.status,
    version: row.version,
    createdBy: row.createdBy,
    updatedBy: row.updatedBy,
    createdAt: row.createdAt.toISOString(),
    updatedAt: row.updatedAt.toISOString(),
    deletedAt: row.deletedAt?.toISOString() ?? null,
  };
}

export function serializeExpense(row: Expense) {
  return {
    id: row.id,
    farmId: row.farmId,
    categoryId: row.categoryId,
    expenseDate: row.expenseDate,
    description: row.description,
    quantity: volume3(row.quantity),
    unit: row.unit,
    rate: money2(row.rate),
    amount: money2(row.amount),
    notes: row.notes,
    receiptObjectKey: row.receiptObjectKey,
    receiptContentType: row.receiptContentType,
    version: row.version,
    createdBy: row.createdBy,
    updatedBy: row.updatedBy,
    createdAt: row.createdAt.toISOString(),
    updatedAt: row.updatedAt.toISOString(),
    voidedAt: row.voidedAt?.toISOString() ?? null,
    deletedAt: row.deletedAt?.toISOString() ?? null,
  };
}

export function serializeCattle(row: Cattle) {
  return {
    id: row.id,
    farmId: row.farmId,
    tag: row.tag,
    name: row.name,
    animalType: row.animalType,
    breed: row.breed,
    dateOfBirth: row.dateOfBirth,
    estimatedAgeYears: row.estimatedAgeYears,
    acquisitionDate: row.acquisitionDate,
    acquisitionCost: row.acquisitionCost ? money2(row.acquisitionCost) : null,
    gender: row.gender,
    lactationStatus: row.lactationStatus,
    productionStatus: row.productionStatus,
    weightKg: row.weightKg,
    notes: row.notes,
    identificationDetails: row.identificationDetails,
    status: row.status,
    photoObjectKey: row.photoObjectKey,
    photoContentType: row.photoContentType,
    version: row.version,
    createdBy: row.createdBy,
    updatedBy: row.updatedBy,
    createdAt: row.createdAt.toISOString(),
    updatedAt: row.updatedAt.toISOString(),
    archivedAt: row.archivedAt?.toISOString() ?? null,
    deletedAt: row.deletedAt?.toISOString() ?? null,
  };
}

export function serializeMilkProduction(row: MilkProduction) {
  return {
    id: row.id,
    farmId: row.farmId,
    cattleId: row.cattleId,
    productionDate: row.productionDate,
    session: row.session,
    litres: volume3(row.litres),
    notes: row.notes,
    version: row.version,
    createdBy: row.createdBy,
    updatedBy: row.updatedBy,
    createdAt: row.createdAt.toISOString(),
    updatedAt: row.updatedAt.toISOString(),
    voidedAt: row.voidedAt?.toISOString() ?? null,
    deletedAt: row.deletedAt?.toISOString() ?? null,
  };
}

export function serializeFeedType(row: FeedType) {
  return {
    id: row.id,
    farmId: row.farmId,
    name: row.name,
    category: row.category,
    unit: row.unit,
    unitCost: row.unitCost ? money2(row.unitCost) : null,
    notes: row.notes,
    status: row.status,
    version: row.version,
    createdBy: row.createdBy,
    updatedBy: row.updatedBy,
    createdAt: row.createdAt.toISOString(),
    updatedAt: row.updatedAt.toISOString(),
    deletedAt: row.deletedAt?.toISOString() ?? null,
  };
}

export function serializeFeedConsumption(row: FeedConsumption) {
  return {
    id: row.id,
    farmId: row.farmId,
    feedTypeId: row.feedTypeId,
    cattleId: row.cattleId,
    groupLabel: row.groupLabel,
    consumedOn: row.consumedOn,
    quantity: volume3(row.quantity),
    estimatedCost: row.estimatedCost ? money2(row.estimatedCost) : null,
    notes: row.notes,
    version: row.version,
    createdBy: row.createdBy,
    updatedBy: row.updatedBy,
    createdAt: row.createdAt.toISOString(),
    updatedAt: row.updatedAt.toISOString(),
    voidedAt: row.voidedAt?.toISOString() ?? null,
    deletedAt: row.deletedAt?.toISOString() ?? null,
  };
}

export function serializeHealthEvent(row: HealthEvent) {
  return {
    id: row.id,
    farmId: row.farmId,
    cattleId: row.cattleId,
    eventType: row.eventType,
    eventDate: row.eventDate,
    title: row.title,
    diagnosis: row.diagnosis,
    medication: row.medication,
    dosage: row.dosage,
    veterinarian: row.veterinarian,
    notes: row.notes,
    treatmentCost: row.treatmentCost ? money2(row.treatmentCost) : null,
    linkedExpenseId: row.linkedExpenseId,
    followUpDate: row.followUpDate,
    nextDueDate: row.nextDueDate,
    version: row.version,
    createdBy: row.createdBy,
    updatedBy: row.updatedBy,
    createdAt: row.createdAt.toISOString(),
    updatedAt: row.updatedAt.toISOString(),
    voidedAt: row.voidedAt?.toISOString() ?? null,
    deletedAt: row.deletedAt?.toISOString() ?? null,
  };
}

export function serializeInventoryCategory(row: InventoryCategory) {
  return {
    id: row.id,
    farmId: row.farmId,
    name: row.name,
    slug: row.slug,
    sortOrder: row.sortOrder,
    isSystemDefault: row.isSystemDefault,
    status: row.status,
    version: row.version,
    createdBy: row.createdBy,
    updatedBy: row.updatedBy,
    createdAt: row.createdAt.toISOString(),
    updatedAt: row.updatedAt.toISOString(),
    deletedAt: row.deletedAt?.toISOString() ?? null,
  };
}

export function serializeInventoryItem(row: InventoryItem) {
  return {
    id: row.id,
    farmId: row.farmId,
    categoryId: row.categoryId,
    name: row.name,
    baseUnit: row.baseUnit,
    conversionFactors: row.conversionFactors ?? {},
    reorderLevel: volume3(row.reorderLevel),
    notes: row.notes,
    status: row.status,
    version: row.version,
    createdBy: row.createdBy,
    updatedBy: row.updatedBy,
    createdAt: row.createdAt.toISOString(),
    updatedAt: row.updatedAt.toISOString(),
    deletedAt: row.deletedAt?.toISOString() ?? null,
  };
}

export function serializeInventoryMovement(row: InventoryMovement) {
  return {
    id: row.id,
    farmId: row.farmId,
    itemId: row.itemId,
    movementType: row.movementType,
    businessDate: row.businessDate,
    entryQty: volume3(row.entryQty),
    entryUnit: row.entryUnit,
    qtyDeltaBase: volume3(row.qtyDeltaBase),
    unitCost: row.unitCost ? money2(row.unitCost) : null,
    lineCost: row.lineCost ? money2(row.lineCost) : null,
    supplier: row.supplier,
    notes: row.notes,
    linkedExpenseId: row.linkedExpenseId,
    activityId: row.activityId,
    activityLineId: row.activityLineId,
    operationId: row.operationId,
    version: row.version,
    createdBy: row.createdBy,
    updatedBy: row.updatedBy,
    createdAt: row.createdAt.toISOString(),
    updatedAt: row.updatedAt.toISOString(),
    voidedAt: row.voidedAt?.toISOString() ?? null,
    deletedAt: row.deletedAt?.toISOString() ?? null,
  };
}

export function serializeCareActivityLine(row: CareActivityLine) {
  return {
    id: row.id,
    farmId: row.farmId,
    activityId: row.activityId,
    cattleId: row.cattleId,
    itemId: row.itemId,
    entryQty: volume3(row.entryQty),
    entryUnit: row.entryUnit,
    qtyBase: volume3(row.qtyBase),
    dosageNote: row.dosageNote,
    sortOrder: row.sortOrder,
    version: row.version,
    createdAt: row.createdAt.toISOString(),
    updatedAt: row.updatedAt.toISOString(),
    voidedAt: row.voidedAt?.toISOString() ?? null,
    deletedAt: row.deletedAt?.toISOString() ?? null,
  };
}

export function serializeCareActivity(
  row: CareActivity,
  lines: CareActivityLine[],
) {
  return {
    id: row.id,
    farmId: row.farmId,
    activityType: row.activityType,
    businessDate: row.businessDate,
    businessAt: row.businessAt?.toISOString() ?? null,
    notes: row.notes,
    lines: lines.map(serializeCareActivityLine),
    version: row.version,
    createdBy: row.createdBy,
    updatedBy: row.updatedBy,
    createdAt: row.createdAt.toISOString(),
    updatedAt: row.updatedAt.toISOString(),
    voidedAt: row.voidedAt?.toISOString() ?? null,
    deletedAt: row.deletedAt?.toISOString() ?? null,
  };
}

export function serializeBreedingEvent(row: BreedingEvent) {
  return {
    id: row.id,
    farmId: row.farmId,
    cattleId: row.cattleId,
    eventType: row.eventType,
    eventDate: row.eventDate,
    method: row.method,
    sireOrSemenId: row.sireOrSemenId,
    result: row.result,
    expectedCalvingDate: row.expectedCalvingDate,
    pregnancyCheckDueDate: row.pregnancyCheckDueDate,
    calfTag: row.calfTag,
    calfGender: row.calfGender,
    notes: row.notes,
    version: row.version,
    createdBy: row.createdBy,
    updatedBy: row.updatedBy,
    createdAt: row.createdAt.toISOString(),
    updatedAt: row.updatedAt.toISOString(),
    voidedAt: row.voidedAt?.toISOString() ?? null,
    deletedAt: row.deletedAt?.toISOString() ?? null,
  };
}
