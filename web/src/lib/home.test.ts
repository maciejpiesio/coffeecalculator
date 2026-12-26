import { describe, it, expect } from 'vitest';
import V from '../../../shared/test-vectors/home-sections.json';
import { homeSections, type HomeInput } from './home';

describe('home sections', () => {
  it.each(V.cases)('$id', c => expect(homeSections(c.input as HomeInput)).toEqual(c.expect));
});
